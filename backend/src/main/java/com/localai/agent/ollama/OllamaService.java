package com.localai.agent.ollama;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import okhttp3.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Local Ollama native /api/chat client, including native tool messages. */
@Service
public class OllamaService {
    @org.springframework.beans.factory.annotation.Autowired
    private ModelApiClient modelApi;
    @Value("${local-ai.ollama.base-url:http://127.0.0.1:11434}")
    private String ollamaBaseUrl;
    @Value("${local-ai.ollama.model:qwen3:1.7b}")
    private String modelName;
    @Value("${local-ai.ollama.timeout-seconds:120}")
    private int timeoutSeconds;
    @Value("${local-ai.ollama.context-length:4096}")
    private int contextLength;
    @Value("${local-ai.ollama.max-tokens:768}")
    private int maxTokens;
    @Value("${local-ai.ollama.think:false}")
    private boolean think;
    private final ObjectMapper mapper = new ObjectMapper();
    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build();

    @Value("${LOCAL_AI_GYING_RESEARCH_MODEL:qwen3:4b-instruct-2507-q4_K_M}")
    private String researchModel;
    public String modelName() {
        try { return modelApi == null ? modelName : modelApi.model("chat", modelName); }
        catch (IOException invalid) { return "未配置有效模型"; }
    }
    public String researchModelName() {
        String local = researchModel==null||researchModel.isBlank()?modelName:researchModel;
        try { return modelApi == null ? local : modelApi.model("research", modelApi.usesApi("research") ? modelName() : local); }
        catch (IOException invalid) { return "未配置有效模型"; }
    }
    public String providerName() {
        try { return modelApi == null ? "ollama" : modelApi.provider("chat").toLowerCase(java.util.Locale.ROOT); }
        catch (IOException invalid) { return "invalid"; }
    }

    public String embeddingModelName(String fallback) throws IOException {
        return modelApi == null ? fallback : modelApi.model("embedding", fallback);
    }

    /** Only loopback endpoints are permitted so workspace evidence cannot leave this machine. */
    private String endpoint(String path) throws OllamaException {
        return endpoint(path, "chat");
    }
    private String endpoint(String path, String role) throws OllamaException {
        String configured = modelApi == null ? "" : modelApi.profile(role).getBaseUrl();
        HttpUrl base = HttpUrl.parse(configured.isBlank() ? ollamaBaseUrl : configured);
        if (base == null || !Set.of("localhost", "127.0.0.1", "::1").contains(base.host())
                || !base.username().isEmpty() || !base.password().isEmpty() || base.query() != null || base.fragment() != null)
            throw new OllamaException("NON_LOCAL_MODEL", "助手仅允许连接本机 Ollama 地址");
        return base.newBuilder().encodedPath(path).query(null).fragment(null).build().toString();
    }

    public ObjectNode chatMessages(ArrayNode messages, ArrayNode tools, long remainingMillis) throws IOException {
        if (modelApi != null && modelApi.usesApi("chat")) return modelApi.chat("chat", modelName(), messages, tools,
                null, Math.max(128, Math.min(maxTokens, 2048)), remainingMillis);
        ObjectNode request = baseRequest();
        request.set("messages", messages);
        if (tools != null && !tools.isEmpty()) request.set("tools", tools);
        JsonNode response = post("/api/chat", request, remainingMillis);
        JsonNode message = response.get("message");
        if (message == null || !message.isObject() || !"assistant".equals(message.path("role").asText()))
            throw new OllamaException("MODEL_RESPONSE_INVALID", "Ollama 未返回有效的助手消息");
        if (message.has("content") && !message.get("content").isTextual())
            throw new OllamaException("MODEL_RESPONSE_INVALID", "Ollama 返回的回答格式无效");
        if (message.has("tool_calls") && !message.get("tool_calls").isArray())
            throw new OllamaException("MODEL_RESPONSE_INVALID", "Ollama 返回的工具调用格式无效");
        // Do not expose any reasoning field in client traces or answers.
        ObjectNode safe = mapper.createObjectNode().put("role", "assistant")
                .put("content", message.path("content").asText(""));
        if (message.has("tool_calls")) safe.set("tool_calls", message.get("tool_calls"));
        return safe;
    }

    public ObjectNode structured(ArrayNode messages,JsonNode schema,long remainingMillis)throws IOException {
        if(!structuredFits(messages))throw new OllamaException("CONTEXT_TOO_LONG","查询内容超过模型上下文预算，请缩短问题");
        if (modelApi != null && modelApi.usesApi("research")) {
            var message = modelApi.chat("research", researchModelName(), messages, null, schema, 768, remainingMillis);
            JsonNode result;
            try (var parser = mapper.getFactory().createParser(message.path("content").asText())) {
                parser.enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
                result = mapper.readTree(parser);
                if (parser.nextToken() != null) throw new IOException("Trailing model JSON");
            } catch (IOException invalid) { throw new OllamaException("MODEL_RESPONSE_INVALID", "模型未返回有效查询计划"); }
            if (result == null || !result.isObject()) throw new OllamaException("MODEL_RESPONSE_INVALID", "模型未返回有效查询计划");
            java.util.List<String> absent = new java.util.ArrayList<>();
            result.fields().forEachRemaining(field -> { if (field.getValue().isNull()) absent.add(field.getKey()); });
            ((ObjectNode) result).remove(absent);
            return (ObjectNode) result;
        }
        ObjectNode request=baseRequest();request.put("model",researchModelName());request.set("messages",messages);request.set("format",schema);
        request.with("options").put("num_predict",768);
        JsonNode response=post("/api/chat",request,remainingMillis,"research");
        if(response.path("done_reason").asText().equals("length"))throw new OllamaException("MODEL_OUTPUT_TRUNCATED","模型查询计划未完整生成");
        JsonNode result=mapper.readTree(response.path("message").path("content").asText(""));
        if(result==null||!result.isObject())throw new OllamaException("MODEL_RESPONSE_INVALID","模型未返回有效查询计划");return (ObjectNode)result;
    }
    /** The schema is a decoding grammar; budget the actual messages and reserve output/framing. */
    public boolean structuredFits(ArrayNode messages){
        int ascii=0,other=0;String text=messages.toString();for(int i=0;i<text.length();i++){if(text.charAt(i)<=127)ascii++;else other++;}
        return (ascii+1)/2+other*2+12*messages.size()<=Math.max(1024,Math.min(contextLength,8192))-768-256;
    }
    public String modelDigest(String name)throws IOException{
        if (modelApi != null && modelApi.usesApi("embedding")) return modelApi.digest(name);
        String wanted=name.contains(":")?name:name+":latest";
        for(JsonNode entry:get("/api/tags","embedding").path("models"))if(wanted.equals(entry.path("name").asText())){
            String digest=entry.path("digest").asText();if(digest.matches("[a-f0-9]{64}"))return digest;
        }
        throw new OllamaException("EMBEDDING_MODEL_MISMATCH","向量模型不存在或摘要无效");
    }
    /** Embeddings run on CPU and are unloaded after use; no second GPU allocation. */
    public ArrayNode embed(String model,java.util.List<String> texts,long remainingMillis)throws IOException {
        if(texts.isEmpty()||texts.size()>32||texts.stream().anyMatch(t->t.length()>6000))throw new OllamaException("EMBEDDING_INPUT_INVALID","无效的向量查询");
        if (modelApi != null && modelApi.usesApi("embedding")) return modelApi.embed(model, texts, remainingMillis);
        ObjectNode request=mapper.createObjectNode().put("model",model).put("truncate",false).put("keep_alive",0);request.set("input",mapper.valueToTree(texts));request.putObject("options").put("num_gpu",0).put("num_ctx",4096);
        JsonNode result=post("/api/embed",request,remainingMillis,"embedding").path("embeddings");
        if(!result.isArray()||result.size()!=texts.size())throw new OllamaException("EMBEDDING_RESPONSE_INVALID","向量响应格式无效");return (ArrayNode)result;
    }
    private ObjectNode baseRequest() {
        ObjectNode request = mapper.createObjectNode().put("model", modelName()).put("stream", false).put("think", think);
        request.putObject("options").put("num_ctx", Math.max(1024, Math.min(contextLength, 8192)))
                .put("num_predict", Math.max(128, Math.min(maxTokens, 2048))).put("temperature", 0.0);
        request.put("keep_alive", "10m");
        return request;
    }
    public String chat(String userPrompt) { return chatWithSystem(null, userPrompt); }
    public String chatWithSystem(String systemPrompt, String userPrompt) {
        ArrayNode messages = mapper.createArrayNode();
        if (systemPrompt != null && !systemPrompt.isBlank()) messages.addObject().put("role", "system").put("content", systemPrompt);
        messages.addObject().put("role", "user").put("content", userPrompt);
        try { return chatMessages(messages, null, timeoutSeconds * 1000L).path("content").asText(); }
        catch (IOException e) { return "Ollama 调用失败：" + e.getMessage(); }
    }
    public String generate(String prompt) {
        try { if (modelApi != null && modelApi.usesApi("chat")) return chat(prompt); }
        catch (IOException invalid) { return "模型配置无效"; }
        ObjectNode body = baseRequest().put("prompt", prompt);
        try { return post("/api/generate", body, timeoutSeconds * 1000L).path("response").asText(); }
        catch (IOException e) { return "Ollama 调用失败：" + e.getMessage(); }
    }
    public boolean isAlive() {
        try { if (modelApi != null && modelApi.usesApi("chat")) return modelApi.models().path("data").isArray(); }
        catch (IOException invalid) { return false; }
        try { return !get("/api/tags").has("error"); }
        catch (IOException e) { return false; }
    }
    public String listModels() {
        try { if (modelApi != null && modelApi.usesApi("chat")) {
            var result = mapper.createObjectNode();
            var models = result.putArray("models");
            for (var entry : modelApi.models().path("data")) if (entry.path("id").isTextual()) models.addObject().put("name", entry.path("id").asText());
            return result.toString();
        } } catch (IOException invalid) { return "{\"error\":\"模型 API 不可用\",\"models\":[]}"; }
        try { return get("/api/tags").toString(); }
        catch (IOException e) { ObjectNode error = mapper.createObjectNode().put("error", e.getMessage()); error.putArray("models"); return error.toString(); }
    }
    private JsonNode get(String path) throws IOException {
        return get(path, "chat");
    }
    private JsonNode get(String path, String role) throws IOException {
        Request request = new Request.Builder().url(endpoint(path,role)).get().build();
        Call call = client.newCall(request);
        call.timeout().timeout(3, TimeUnit.SECONDS);
        return execute(call);
    }
    private JsonNode post(String path, JsonNode body, long remainingMillis) throws IOException {
        return post(path, body, remainingMillis, "chat");
    }
    private JsonNode post(String path, JsonNode body, long remainingMillis, String role) throws IOException {
        if (remainingMillis <= 0) throw new OllamaException("TIMEOUT", "助手执行超时");
        Request request = new Request.Builder().url(endpoint(path,role))
                .post(RequestBody.create(body.toString(), MediaType.get("application/json; charset=utf-8"))).build();
        Call call = client.newCall(request);
        call.timeout().timeout(Math.max(1, Math.min(remainingMillis, Math.max(1, timeoutSeconds) * 1000L)), TimeUnit.MILLISECONDS);
        return execute(call);
    }
    private JsonNode execute(Call call) throws IOException {
        try (Response response = call.execute()) {
            if (!response.isSuccessful()) {
                if (response.code() == 404) throw new OllamaException("MODEL_NOT_FOUND", "Ollama 未找到配置模型，请先下载 " + modelName);
                throw new OllamaException("MODEL_HTTP_ERROR", "Ollama 返回 HTTP " + response.code());
            }
            if (response.body() == null) throw new OllamaException("MODEL_RESPONSE_INVALID", "Ollama 返回空响应");
            byte[] bytes = response.body().byteStream().readNBytes(1024 * 1024 + 1);
            if (bytes.length > 1024 * 1024) throw new OllamaException("MODEL_RESPONSE_INVALID", "Ollama 响应超过大小上限");
            JsonNode json = mapper.readTree(bytes);
            if (json == null || !json.isObject() || json.has("error"))
                throw new OllamaException("MODEL_RESPONSE_INVALID", "Ollama 返回错误或无效响应");
            return json;
        } catch (java.io.InterruptedIOException e) {
            throw new OllamaException("TIMEOUT", "Ollama 推理超时，请稍后重试");
        } catch (java.net.ConnectException e) {
            throw new OllamaException("MODEL_UNAVAILABLE", "无法连接本机 Ollama，请先启动模型服务");
        }
    }
    public static class OllamaException extends IOException {
        private final String code;
        public OllamaException(String code, String message) { super(message); this.code = code; }
        public String code() { return code; }
    }
}
