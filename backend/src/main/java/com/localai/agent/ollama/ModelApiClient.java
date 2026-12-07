package com.localai.agent.ollama;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import org.springframework.stereotype.Component;

@Component
public class ModelApiClient {
    private volatile java.util.Map<String, ModelApiProperties.Profile> runtime = java.util.Map.of();
    private volatile long runtimeVersion;
    private final java.util.Map<String, Long> unavailableUntil = new java.util.HashMap<>();
    private final Set<String> responsesSites = new HashSet<>();
    private final ModelApiProperties properties;
    private final ObjectMapper mapper = new ObjectMapper();
    private final OkHttpClient http = new OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).build();

    public ModelApiClient(ModelApiProperties properties) { this.properties = properties; }

    public long runtimeVersion() { return runtimeVersion; }

    public synchronized void applySettings(JsonNode document) throws IOException {
        if (!document.path("version").isIntegralNumber() || document.path("version").asLong() < 0
                || !document.path("profiles").isObject()) throw error("MODEL_CONFIG_INVALID", "模型配置同步格式无效");
        long version = document.path("version").asLong();
        if (version == runtimeVersion) return;
        java.util.Map<String, ModelApiProperties.Profile> profiles = new java.util.HashMap<>();
        for (String role : Set.of("chat", "research", "embedding")) {
            JsonNode input = document.path("profiles").path(role);
            if (input.isMissingNode()) continue;
            var profile = new ModelApiProperties.Profile();
            profile.setProvider(input.path("provider").asText());
            profile.setBaseUrl(input.path("baseUrl").asText());
            profile.setModel(input.path("model").asText());
            profile.setApiKey(input.path("apiKey").asText());
            profile.setRevision(input.path("revision").asText());
            profile.setStructuredMode(input.path("structuredMode").asText());
            profile.setApiFormat(input.path("apiFormat").asText("AUTO"));
            HttpUrl base = HttpUrl.parse(profile.getBaseUrl());
            if (!Set.of("OLLAMA", "OPENAI").contains(profile.getProvider()) || base == null
                    || !base.username().isEmpty() || !base.password().isEmpty() || base.query() != null || base.fragment() != null
                    || !base.isHttps() && !Set.of("127.0.0.1", "localhost", "::1").contains(base.host())
                    || "OLLAMA".equals(profile.getProvider()) && !Set.of("127.0.0.1", "localhost", "::1").contains(base.host())
                    || !profile.getModel().matches("[A-Za-z0-9][A-Za-z0-9_.:/-]{0,99}")
                    || !Set.of("JSON_SCHEMA", "JSON_OBJECT").contains(profile.getStructuredMode())
                    || !Set.of("AUTO", "CHAT_COMPLETIONS", "RESPONSES").contains(profile.getApiFormat())
                    || profile.getApiKey().length() > 4096 || profile.getApiKey().chars().anyMatch(character -> character < 33 || character > 126)
                    || "embedding".equals(role) && "OPENAI".equals(profile.getProvider()) && profile.getRevision().isBlank())
                throw error("MODEL_CONFIG_INVALID", "模型配置同步校验失败");
            profiles.put(role, profile);
            JsonNode sites = input.path("fallbacks");
            if (!sites.isMissingNode()) {
                if (!sites.isArray() || sites.size() > 3 || "embedding".equals(role) && !sites.isEmpty())
                    throw error("MODEL_CONFIG_INVALID", "向量模型不允许跨站点切换；最多配置三个备用站点");
                var fallbacks = new java.util.ArrayList<ModelApiProperties.Fallback>();
                var ids = new HashSet<String>();
                var addresses = new HashSet<String>();
                addresses.add(profile.getBaseUrl().replaceAll("/+$", ""));
                for (var site : sites) {
                    var fallback = new ModelApiProperties.Fallback();
                    fallback.setId(site.path("id").asText()); fallback.setLabel(site.path("label").asText());
                    fallback.setBaseUrl(site.path("baseUrl").asText()); fallback.setApiKey(site.path("apiKey").asText());
                    fallback.setModel(site.path("model").asText("").trim());
                    fallback.setEnabled(site.path("enabled").asBoolean());
                    fallback.setApiFormat(site.path("apiFormat").asText("AUTO"));
                    if (!fallback.getId().matches("[A-Za-z0-9_-]{1,64}") || !ids.add(fallback.getId())
                            || !site.path("enabled").isBoolean() || !site.path("baseUrl").isTextual()
                            || site.has("model") && !site.path("model").isTextual()
                            || !fallback.getModel().isEmpty() && !fallback.getModel().matches("[A-Za-z0-9][A-Za-z0-9_.:/-]{0,99}")
                            || !Set.of("AUTO", "CHAT_COMPLETIONS", "RESPONSES").contains(fallback.getApiFormat())
                            || !addresses.add(fallback.getBaseUrl().replaceAll("/+$", "")))
                        throw error("MODEL_CONFIG_INVALID", "备用站点配置无效");
                    var candidate = new ModelApiProperties.Profile();
                    candidate.setBaseUrl(fallback.getBaseUrl()); candidate.setApiKey(fallback.getApiKey());
                    endpoint(candidate, ""); key(candidate);
                    fallbacks.add(fallback);
                }
                profile.setFallbacks(java.util.List.copyOf(fallbacks));
            }
        }
        runtime = java.util.Map.copyOf(profiles);
        runtimeVersion = version;
        unavailableUntil.clear();
        responsesSites.clear();
    }

    private ModelApiProperties.Profile configured(String role) {
        var override = runtime.get(role);
        if (override != null) return override;
        return switch (role) {
            case "research" -> properties.getResearch();
            case "embedding" -> properties.getEmbedding();
            default -> properties.getChat();
        };
    }

    public ModelApiProperties.Profile profile(String role) {
        var configured = configured(role);
        if ("research".equals(role) && configured.getProvider().isBlank()) {
            var inherited = new ModelApiProperties.Profile();
            var chat = properties.getChat();
            inherited.setProvider(chat.getProvider()); inherited.setBaseUrl(chat.getBaseUrl());
            inherited.setApiKey(chat.getApiKey()); inherited.setApiKeyFile(chat.getApiKeyFile());
            inherited.setModel(configured.getModel().isBlank() ? chat.getModel() : configured.getModel());
            inherited.setStructuredMode(configured.getStructuredMode());
            return inherited;
        }
        return configured;
    }

    public String provider(String role) throws IOException {
        String value = profile(role).getProvider().toUpperCase(java.util.Locale.ROOT);
        if (value.isBlank()) value = "OLLAMA";
        if (!Set.of("OLLAMA", "OPENAI").contains(value)) throw error("MODEL_CONFIG_INVALID", "模型 provider 必须为 OLLAMA 或 OPENAI");
        return value;
    }

    public boolean usesApi(String role) throws IOException { return "OPENAI".equals(provider(role)); }

    public String model(String role, String fallback) throws IOException {
        String value = profile(role).getModel();
        if (value.isBlank()) value = fallback;
        if (value == null || !value.matches("[A-Za-z0-9][A-Za-z0-9_.:/-]{0,159}")) throw error("MODEL_CONFIG_INVALID", "模型名称无效");
        return value;
    }

    private HttpUrl endpoint(String role, String route) throws IOException {
        return endpoint(profile(role), route);
    }

    private HttpUrl endpoint(ModelApiProperties.Profile profile, String route) throws IOException {
        HttpUrl base = HttpUrl.parse(profile.getBaseUrl());
        if (base == null || !base.username().isEmpty() || !base.password().isEmpty()
                || base.query() != null || base.fragment() != null
                || !base.isHttps() && !Set.of("127.0.0.1", "localhost", "::1").contains(base.host())) {
            throw error("MODEL_CONFIG_INVALID", "外部模型站点须使用 HTTPS；本机 OpenAI 兼容服务可使用 HTTP，不允许地址内嵌凭据");
        }
        String prefix = base.encodedPath().replaceAll("/+$", "");
        if (prefix.isEmpty()) prefix = "/v1";
        return base.newBuilder().encodedPath(prefix + route).build();
    }

    private String key(String role) throws IOException {
        return key(profile(role));
    }

    private String key(ModelApiProperties.Profile config) throws IOException {
        String value = config.getApiKey();
        if (!config.getApiKeyFile().isBlank()) {
            Path file = Path.of(config.getApiKeyFile());
            if (!Files.isRegularFile(file) || Files.size(file) > 8192) throw error("MODEL_CONFIG_INVALID", "模型密钥文件不可用");
            value = Files.readString(file, StandardCharsets.UTF_8).strip();
        }
        if (value.length() > 4096 || value.chars().anyMatch(character -> character < 33 || character > 126)) {
            throw error("MODEL_CONFIG_INVALID", "模型密钥格式无效");
        }
        return value;
    }

    public synchronized ObjectNode chat(String role, String fallbackModel, ArrayNode messages, ArrayNode tools,
            JsonNode schema, int maxTokens, long remainingMillis) throws IOException {
        var request = mapper.createObjectNode().put("model", model(role, fallbackModel)).put("stream", false)
                .put("max_tokens", maxTokens).put("temperature", 0);
        request.set("messages", wireMessages(messages));
        if (tools != null && !tools.isEmpty()) request.set("tools", tools);
        if (schema != null) {
            var format = request.putObject("response_format");
            String mode = profile(role).getStructuredMode().toUpperCase(java.util.Locale.ROOT);
            if ("JSON_OBJECT".equals(mode)) format.put("type", "json_object");
            else if ("JSON_SCHEMA".equals(mode)) {
                format.put("type", "json_schema");
                format.putObject("json_schema").put("name", "gying_response").put("strict", true).set("schema", strictSchema(schema));
            } else throw error("MODEL_CONFIG_INVALID", "结构化模式必须为 JSON_SCHEMA 或 JSON_OBJECT");
        }
        JsonNode response = exchange(role, "/chat/completions", request, remainingMillis);
        var choices = response.path("choices");
        if (!choices.isArray() || choices.size() != 1) throw error("MODEL_RESPONSE_INVALID", "模型响应缺少唯一助手消息");
        var choice = choices.get(0);
        if (Set.of("length", "content_filter").contains(choice.path("finish_reason").asText())) throw error("MODEL_OUTPUT_TRUNCATED", "模型回答被截断或过滤");
        var message = choice.path("message");
        if (!"assistant".equals(message.path("role").asText())
                || message.hasNonNull("content") && !message.path("content").isTextual()) throw error("MODEL_RESPONSE_INVALID", "模型助手消息格式无效");
        var safe = mapper.createObjectNode().put("role", "assistant").put("content", message.path("content").asText(""));
        if (message.hasNonNull("tool_calls")) {
            var calls = message.path("tool_calls");
            if (!calls.isArray() || calls.size() > 8) throw error("MODEL_RESPONSE_INVALID", "模型工具调用格式无效");
            var normalized = safe.putArray("tool_calls");
            var ids = new HashSet<String>();
            for (var call : calls) {
                String id = call.path("id").asText("");
                String name = call.path("function").path("name").asText("");
                var arguments = call.path("function").path("arguments");
                if (!"function".equals(call.path("type").asText()) || !id.matches("[A-Za-z0-9_-]{1,128}")
                        || !ids.add(id) || !name.matches("[A-Za-z0-9_]{1,80}") || !arguments.isTextual()
                        || arguments.asText().length() > 8192) throw error("MODEL_RESPONSE_INVALID", "模型工具调用格式无效");
                JsonNode parsed = parse(arguments.asText().getBytes(StandardCharsets.UTF_8));
                if (!parsed.isObject()) throw error("MODEL_RESPONSE_INVALID", "工具参数必须为 JSON 对象");
                normalized.addObject().put("id", id).put("type", "function").putObject("function")
                        .put("name", name).set("arguments", parsed);
            }
        }
        return safe;
    }

    private JsonNode strictSchema(JsonNode original) {
        ObjectNode result = (ObjectNode) original.deepCopy();
        if (result.path("properties").isObject()) {
            var originallyRequired = new HashSet<String>();
            result.path("required").forEach(field -> originallyRequired.add(field.asText()));
            ObjectNode fields = (ObjectNode) result.path("properties");
            var required = result.putArray("required");
            fields.fieldNames().forEachRemaining(name -> {
                JsonNode field = strictSchema(fields.get(name));
                if (!originallyRequired.contains(name)) {
                    var nullable = mapper.createObjectNode();
                    nullable.putArray("anyOf").add(field).addObject().put("type", "null");
                    field = nullable;
                }
                fields.set(name, field);
                required.add(name);
            });
            result.put("additionalProperties", false);
        }
        if (result.path("items").isObject()) result.set("items", strictSchema(result.path("items")));
        for (String composition : java.util.List.of("anyOf", "oneOf", "allOf")) {
            if (result.path(composition).isArray()) {
                var alternatives = mapper.createArrayNode();
                result.path(composition).forEach(alternative -> alternatives.add(strictSchema(alternative)));
                result.set(composition, alternatives);
            }
        }
        return result;
    }

    private ArrayNode wireMessages(ArrayNode messages) throws IOException {
        var result = mapper.createArrayNode();
        for (var original : messages) {
            var message = (ObjectNode) original.deepCopy();
            message.remove("tool_name");
            if ("tool".equals(message.path("role").asText()) && message.path("tool_call_id").asText().isBlank()) {
                throw error("MODEL_RESPONSE_INVALID", "工具结果缺少调用 ID");
            }
            for (var call : message.path("tool_calls")) {
                var function = (ObjectNode) call.path("function");
                if (function.path("arguments").isObject()) function.put("arguments", function.get("arguments").toString());
            }
            result.add(message);
        }
        return result;
    }

    public synchronized ArrayNode embed(String model, java.util.List<String> texts, long remainingMillis) throws IOException {
        var request = mapper.createObjectNode().put("model", model).put("encoding_format", "float");
        request.set("input", mapper.valueToTree(texts));
        var response = exchange("embedding", "/embeddings", request, remainingMillis);
        var data = response.path("data");
        if (!data.isArray() || data.size() != texts.size()) throw error("EMBEDDING_RESPONSE_INVALID", "向量响应数量无效");
        var ordered = new JsonNode[texts.size()];
        for (var item : data) {
            var index = item.path("index");
            int position = index.asInt(-1);
            var vector = item.path("embedding");
            if (!index.isIntegralNumber() || position < 0 || position >= ordered.length || ordered[position] != null
                    || !vector.isArray() || vector.size() < 32 || vector.size() > 4096) throw error("EMBEDDING_RESPONSE_INVALID", "向量响应格式无效");
            for (var coordinate : vector) if (!coordinate.isNumber() || !Double.isFinite(coordinate.asDouble())) throw error("EMBEDDING_RESPONSE_INVALID", "向量数值无效");
            ordered[position] = vector;
        }
        var result = mapper.createArrayNode();
        for (var vector : ordered) result.add(vector);
        return result;
    }

    public synchronized String digest(String model) throws IOException {
        String revision = profile("embedding").getRevision();
        if (revision.isBlank() || revision.length() > 160 || revision.chars().anyMatch(character -> character < 32)) {
            throw error("EMBEDDING_MODEL_MISMATCH", "外部向量模型须配置固定版本，并使用该版本重建索引");
        }
        String identity = "OPENAI\n" + endpoint("embedding", "").toString().replaceAll("/+$", "") + "\n" + model + "\n" + revision;
        try { return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException unavailable) { throw new IOException("SHA-256 unavailable"); }
    }

    public synchronized JsonNode models() throws IOException { return exchange("chat", "/models", null, 3000); }

    private JsonNode exchange(String role, String route, JsonNode body, long remainingMillis) throws IOException {
        if (remainingMillis <= 0) throw error("TIMEOUT", "模型执行超时");
        var primary = profile(role);
        if (primary.getFallbacks().size() > 3 || "embedding".equals(role) && !primary.getFallbacks().isEmpty())
            throw error("MODEL_CONFIG_INVALID", "向量模型不允许跨站点切换；最多配置三个备用站点");
        var sites = new java.util.ArrayList<ModelApiProperties.Profile>();
        sites.add(primary);
        for (var fallback : primary.getFallbacks()) {
            if (!fallback.isEnabled()) continue;
            var candidate = new ModelApiProperties.Profile();
            candidate.setBaseUrl(fallback.getBaseUrl()); candidate.setApiKey(fallback.getApiKey());
            candidate.setModel(fallback.getModel().trim());
            candidate.setApiFormat(fallback.getApiFormat());
            sites.add(candidate);
        }
        for (var site : sites) {
            endpoint(site, route); key(site);
            if (!site.getModel().isBlank() && !site.getModel().matches("[A-Za-z0-9][A-Za-z0-9_.:/-]{0,159}"))
                throw error("MODEL_CONFIG_INVALID", "备用模型名称无效");
        }
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(Math.min(120000, remainingMillis));
        for (int index = 0; index < sites.size(); index++) {
            var site = sites.get(index);
            JsonNode siteBody = body == null ? null : body.deepCopy();
            if (index > 0 && siteBody != null && !site.getModel().isBlank()) ((ObjectNode) siteBody).put("model", site.getModel());
            String identity = role + "\n" + site.getBaseUrl() + "\n" + (siteBody == null ? "" : siteBody.path("model").asText()) + "\n" + key(site).hashCode();
            if (sites.size() > 1 && unavailableUntil.getOrDefault(identity, 0L) > System.nanoTime()) continue;
            long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
            if (remaining <= 0) throw error("TIMEOUT", "模型执行超时");
            long budget = sites.size() == 1 ? remaining : Math.min(30000, Math.max(1, remaining / (sites.size() - index)));
            try {
                JsonNode response = exchangeSite(site, route, siteBody, budget);
                unavailableUntil.remove(identity);
                return response;
            } catch (RetryableFailure unavailable) {
                unavailableUntil.entrySet().removeIf(entry -> entry.getValue() < System.nanoTime());
                unavailableUntil.put(identity, System.nanoTime() + TimeUnit.SECONDS.toNanos(30));
                if (sites.size() == 1) throw unavailable.failure;
            }
        }
        throw error("MODEL_UNAVAILABLE", "所有模型站点暂不可用，请稍后重试");
    }

    private JsonNode exchangeSite(ModelApiProperties.Profile site, String route, JsonNode body,
            long remainingMillis) throws IOException {
        if (remainingMillis <= 0) throw error("TIMEOUT", "模型执行超时");
        long started = System.nanoTime();
        String identity = site.getBaseUrl() + "\n" + (body == null ? "" : body.path("model").asText());
        boolean responses = "/chat/completions".equals(route) && ("RESPONSES".equals(site.getApiFormat())
                || "AUTO".equals(site.getApiFormat()) && responsesSites.contains(identity));
        var request = new Request.Builder().url(endpoint(site, responses ? "/responses" : route))
                .header("User-Agent", "GYing-Movie/1.0");
        String key = key(site);
        if (!key.isBlank()) request.header("Authorization", "Bearer " + key);
        if (body == null) request.get();
        else request.post(RequestBody.create((responses ? ResponsesProtocol.request(body) : body).toString(), MediaType.get("application/json; charset=utf-8")));
        var call = http.newCall(request.build());
        call.timeout().timeout(Math.min(120000, remainingMillis), TimeUnit.MILLISECONDS);
        try (var response = call.execute()) {
            if (!response.isSuccessful()) {
                if (response.code() == 400 && !responses && "/chat/completions".equals(route) && "AUTO".equals(site.getApiFormat())
                        && response.body() != null) {
                    byte[] diagnostic = response.body().byteStream().readNBytes(32769);
                    JsonNode hint = null;
                    if (diagnostic.length > 0 && diagnostic.length <= 32768) {
                        try { hint = parse(diagnostic); } catch (IOException invalidHint) { }
                    }
                    if (hint != null && ResponsesProtocol.required(hint)) {
                        if (responsesSites.size() >= 64) responsesSites.clear();
                        responsesSites.add(identity);
                        response.close();
                        return exchangeSite(site, route, body, remainingMillis - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
                    }
                }
                var failure = error("MODEL_HTTP_ERROR", "模型 API 返回 HTTP " + response.code());
                if (response.code() == 408 || response.code() == 429 || response.code() >= 500 && response.code() <= 599)
                    throw new RetryableFailure(failure);
                throw failure;
            }
            if (response.body() == null) throw error("MODEL_RESPONSE_INVALID", "模型 API 返回空响应");
            byte[] bytes = response.body().byteStream().readNBytes(1024 * 1024 + 1);
            if (bytes.length > 1024 * 1024) throw error("MODEL_RESPONSE_INVALID", "模型 API 响应过大");
            JsonNode parsed = parse(bytes);
            if (!parsed.isObject() || parsed.hasNonNull("error")) throw error("MODEL_RESPONSE_INVALID", "模型 API 响应无效");
            return responses ? ResponsesProtocol.response(parsed) : parsed;
        } catch (RetryableFailure retryable) { throw retryable; }
        catch (java.io.InterruptedIOException timeout) {
            if (Thread.currentThread().isInterrupted()) throw error("TIMEOUT", "模型调用已取消");
            throw new RetryableFailure(error("TIMEOUT", "模型 API 调用超时"));
        }
        catch (OllamaService.OllamaException known) { throw known; }
        catch (IOException unavailable) { throw new RetryableFailure(error("MODEL_UNAVAILABLE", "模型 API 不可用，请检查站点、密钥及模型配置")); }
    }

    private static final class RetryableFailure extends IOException {
        private final OllamaService.OllamaException failure;
        private RetryableFailure(OllamaService.OllamaException failure) { this.failure = failure; }
    }

    private JsonNode parse(byte[] bytes) throws IOException {
        try (var parser = mapper.getFactory().createParser(bytes)) {
            parser.enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
            JsonNode result = mapper.readTree(parser);
            if (result == null || parser.nextToken() != null) throw error("MODEL_RESPONSE_INVALID", "模型 JSON 响应无效");
            return result;
        } catch (com.fasterxml.jackson.core.JsonProcessingException invalid) { throw error("MODEL_RESPONSE_INVALID", "模型 JSON 响应无效"); }
    }

    private OllamaService.OllamaException error(String code, String message) { return new OllamaService.OllamaException(code, message); }
}
