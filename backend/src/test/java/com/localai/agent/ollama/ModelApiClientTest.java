package com.localai.agent.ollama;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ModelApiClientTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private HttpServer server;
    private ModelApiProperties properties;
    private ModelApiClient client;
    private final AtomicReference<ObjectNode> sent = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();

    @BeforeEach void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        properties = new ModelApiProperties();
        properties.getChat().setProvider("OPENAI");
        properties.getChat().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/proxy/v1");
        properties.getChat().setModel("test-model");
        properties.getChat().setApiKey("test-key");
        client = new ModelApiClient(properties);
    }

    @AfterEach void cleanup() { server.stop(0); }

    private void response(String route, String body) {
        server.createContext("/proxy/v1" + route, exchange -> {
            sent.set((ObjectNode) mapper.readTree(exchange.getRequestBody()));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes); exchange.close();
        });
        server.start();
    }

    @Test void preservesNativeToolIdsAndConvertsArgumentsInBothDirections() throws Exception {
        var envelope = mapper.createObjectNode();
        envelope.putArray("choices").addObject().put("finish_reason", "tool_calls").putObject("message")
                .put("role", "assistant").putNull("content").putArray("tool_calls").addObject()
                .put("id", "call_one").put("type", "function").putObject("function")
                .put("name", "listFiles").put("arguments", "{\"path\":\".\"}");
        response("/chat/completions", envelope.toString());
        var messages = mapper.createArrayNode().addObject().put("role", "user").put("content", "files");
        var array = mapper.createArrayNode().add(messages);
        var result = client.chat("chat", "fallback", array, null, null, 256, 3000);
        assertThat(result.path("tool_calls").get(0).path("id").asText()).isEqualTo("call_one");
        assertThat(result.path("tool_calls").get(0).path("function").path("arguments").path("path").asText()).isEqualTo(".");
        array.add(result);
        array.addObject().put("role", "tool").put("tool_name", "listFiles").put("tool_call_id", "call_one").put("content", "{}");
        client.chat("chat", "fallback", array, null, null, 256, 3000);
        assertThat(sent.get().path("messages").get(1).path("tool_calls").get(0).path("function").path("arguments").isTextual()).isTrue();
        assertThat(sent.get().path("messages").get(2).has("tool_name")).isFalse();
        assertThat(sent.get().path("messages").get(2).path("tool_call_id").asText()).isEqualTo("call_one");
        assertThat(authorization.get()).isEqualTo("Bearer test-key");
        assertThat(sent.get().has("options")).isFalse();
    }

    @Test void structuredResearchInheritsChatEndpointButHasIndependentModel() throws Exception {
        properties.getResearch().setModel("research-model");
        response("/chat/completions", "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"role\":\"assistant\",\"content\":\"{}\"}}]}");
        assertThat(client.usesApi("research")).isTrue();
        client.chat("research", "fallback", mapper.createArrayNode(), null, mapper.createObjectNode().put("type", "object"), 768, 3000);
        assertThat(sent.get().path("model").asText()).isEqualTo("research-model");
        assertThat(sent.get().path("response_format").path("json_schema").path("strict").asBoolean()).isTrue();
    }

    @Test void strictSchemaRequiresNullableOptionalFieldsWithoutChangingTheLocalSchema() throws Exception {
        response("/chat/completions", "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"role\":\"assistant\",\"content\":\"{}\"}}]}");
        var schema = mapper.createObjectNode().put("type", "object");
        schema.putArray("required").add("intent");
        schema.putObject("properties").putObject("intent").put("type", "string");
        schema.with("properties").putObject("yearFrom").put("type", "integer");
        client.chat("research", "fallback", mapper.createArrayNode(), null, schema, 768, 3000);
        var wire = sent.get().path("response_format").path("json_schema").path("schema");
        assertThat(wire.path("required").size()).isEqualTo(2);
        assertThat(wire.path("additionalProperties").asBoolean(true)).isFalse();
        assertThat(wire.path("properties").path("intent").path("type").asText()).isEqualTo("string");
        assertThat(wire.path("properties").path("yearFrom").path("anyOf").get(1).path("type").asText()).isEqualTo("null");
        assertThat(schema.path("required").size()).isEqualTo(1);
        assertThat(schema.path("properties").path("yearFrom").has("anyOf")).isFalse();
    }

    @Test void structuredApiNullFieldsPreserveTheExistingOmittedConditionContract() throws Exception {
        var envelope = mapper.createObjectNode();
        envelope.putArray("choices").addObject().put("finish_reason", "stop").putObject("message")
                .put("role", "assistant").put("content", "{\"intent\":\"search\",\"yearFrom\":null}");
        response("/chat/completions", envelope.toString());
        var service = new OllamaService();
        org.springframework.test.util.ReflectionTestUtils.setField(service, "modelApi", client);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "modelName", "test-model");
        org.springframework.test.util.ReflectionTestUtils.setField(service, "contextLength", 4096);
        var result = service.structured(mapper.createArrayNode(), mapper.createObjectNode().put("type", "object"), 3000);
        assertThat(result.path("intent").asText()).isEqualTo("search");
        assertThat(result.has("yearFrom")).isFalse();
    }

    @Test void rejectsInsecureRemoteUrlsAndEmbeddedCredentialsWithoutNetwork() {
        for (String base : List.of("http://remote.example/v1", "https://user@remote.example/v1",
                "https://remote.example/v1?key=secret", "https://remote.example/v1#fragment")) {
            properties.getChat().setBaseUrl(base);
            assertThatThrownBy(() -> client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 1000))
                    .isInstanceOf(OllamaService.OllamaException.class).hasMessageNotContaining("secret");
        }
    }

    @Test void refusesRedirectWithoutForwardingApiKey() throws Exception {
        server.createContext("/proxy/v1/chat/completions", exchange -> {
            exchange.getResponseHeaders().add("Location", "https://untrusted.example");
            exchange.sendResponseHeaders(302, -1); exchange.close();
        });
        server.start();
        assertThatThrownBy(() -> client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 3000)).hasMessageContaining("302");
    }

    @Test void doesNotExposeProviderErrors() throws Exception {
        response("/chat/completions", "{\"error\":{\"message\":\"private-provider-body test-key\"}}");
        assertThatThrownBy(() -> client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 3000))
                .hasMessageNotContaining("test-key").hasMessageNotContaining("private-provider-body");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CHAT_COMPLETIONS", "RESPONSES"})
    void acceptsNullErrorInSuccessfulChatAndStructuredResearch(String format) throws Exception {
        properties.getChat().setApiFormat(format);
        properties.getResearch().setProvider("OPENAI");
        properties.getResearch().setBaseUrl(properties.getChat().getBaseUrl());
        properties.getResearch().setApiFormat(format);
        var envelope = mapper.createObjectNode().putNull("error");
        if ("RESPONSES".equals(format)) envelope.put("status", "completed").putArray("output").addObject()
                .put("type", "message").put("role", "assistant").putArray("content").addObject()
                .put("type", "output_text").put("text", "{\"answer\":323}");
        else envelope.putArray("choices").addObject().put("finish_reason", "stop").putObject("message")
                .put("role", "assistant").put("content", "{\"answer\":323}");
        response("RESPONSES".equals(format) ? "/responses" : "/chat/completions", envelope.toString());
        for (String role : List.of("chat", "research")) {
            var schema = "research".equals(role) ? mapper.createObjectNode().put("type", "object") : null;
            assertThat(client.chat(role, "fallback", mapper.createArrayNode(), null, schema, 256, 3000)
                    .path("content").asText()).isEqualTo("{\"answer\":323}");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "false", "\"private-provider-body test-key\""})
    void rejectsNonNullErrorsEvenWithValidResponsesAndDoesNotExposeThem(String errorJson) throws Exception {
        properties.getChat().setApiFormat("RESPONSES");
        var envelope = mapper.createObjectNode().put("status", "completed");
        envelope.set("error", mapper.readTree(errorJson));
        envelope.putArray("output").addObject().put("type", "message").put("role", "assistant")
                .putArray("content").addObject().put("type", "output_text").put("text", "ok");
        response("/responses", envelope.toString());
        var fallback = new ModelApiProperties.Fallback();
        fallback.setBaseUrl("http://127.0.0.1:1/v1");
        properties.getChat().setFallbacks(List.of(fallback));
        assertThatThrownBy(() -> client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 3000))
                .isInstanceOf(OllamaService.OllamaException.class).hasMessageContaining("响应无效")
                .hasMessageNotContaining("private-provider-body").hasMessageNotContaining("test-key");
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "{\"path\":\".\",\"path\":\"private\"}", "{} {}", "not-json"})
    void refusesMalformedToolArguments(String arguments) throws Exception {
        var envelope = mapper.createObjectNode();
        envelope.putArray("choices").addObject().put("finish_reason", "tool_calls").putObject("message")
                .put("role", "assistant").putNull("content").putArray("tool_calls").addObject()
                .put("id", "call_one").put("type", "function").putObject("function")
                .put("name", "listFiles").put("arguments", arguments);
        response("/chat/completions", envelope.toString());
        assertThatThrownBy(() -> client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 3000))
                .isInstanceOf(OllamaService.OllamaException.class).hasMessageNotContaining("private");
    }

    @Test void rejectsDuplicateToolIdsAndTrailingEnvelopeJson() throws Exception {
        var envelope = mapper.createObjectNode();
        var calls = envelope.putArray("choices").addObject().put("finish_reason", "tool_calls").putObject("message")
                .put("role", "assistant").putNull("content").putArray("tool_calls");
        for (int index = 0; index < 2; index++) calls.addObject().put("id", "same_id").put("type", "function")
                .putObject("function").put("name", "listFiles").put("arguments", "{}");
        response("/chat/completions", envelope.toString());
        assertThatThrownBy(() -> client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 3000))
                .isInstanceOf(OllamaService.OllamaException.class);
        server.removeContext("/proxy/v1/chat/completions");
        server.createContext("/proxy/v1/chat/completions", exchange -> {
            byte[] bytes = "{} {}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes); exchange.close();
        });
        assertThatThrownBy(() -> client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 3000))
                .isInstanceOf(OllamaService.OllamaException.class);
    }

    @Test void readsPrivateKeyFileAndRejectsExhaustedDeadline(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temporary) throws Exception {
        var file = temporary.resolve("model-key.txt");
        java.nio.file.Files.writeString(file, "file-key\n");
        properties.getChat().setApiKeyFile(file.toString());
        response("/chat/completions", "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"role\":\"assistant\",\"content\":\"ok\"}}]}");
        client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 3000);
        assertThat(authorization.get()).isEqualTo("Bearer file-key");
        assertThatThrownBy(() -> client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 0))
                .isInstanceOf(OllamaService.OllamaException.class).hasMessageContaining("超时");
    }

    @Test void embeddingResultsAreOrderedAndModelIdentityRequiresExplicitRevision() throws Exception {
        properties.getEmbedding().setProvider("OPENAI");
        properties.getEmbedding().setBaseUrl(properties.getChat().getBaseUrl());
        assertThatThrownBy(() -> client.digest("embed-model")).hasMessageContaining("固定版本");
        properties.getEmbedding().setRevision("version-one");
        String first = client.digest("embed-model");
        properties.getEmbedding().setRevision("version-two");
        assertThat(client.digest("embed-model")).isNotEqualTo(first);
        var response = mapper.createObjectNode().putNull("error");
        var data = response.putArray("data");
        for (int index : List.of(1, 0)) {
            var vector = data.addObject().put("index", index).putArray("embedding");
            for (int coordinate = 0; coordinate < 32; coordinate++) vector.add(index + 1);
        }
        response("/embeddings", response.toString());
        var vectors = client.embed("embed-model", List.of("one", "two"), 3000);
        assertThat(vectors.get(0).get(0).asDouble()).isEqualTo(1);
        assertThat(vectors.get(1).get(0).asDouble()).isEqualTo(2);
    }

    @Test void defaultProfilesKeepGenerationAndEmbeddingsLocal() throws Exception {
        var local = new ModelApiClient(new ModelApiProperties());
        assertThat(local.usesApi("chat")).isFalse();
        assertThat(local.usesApi("research")).isFalse();
        assertThat(local.usesApi("embedding")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {408, 429, 500, 503})
    void switchesUnavailableSitesWithIndependentKeysAndSkipsCoolingPrimary(int status) throws Exception {
        var primaryCalls = new java.util.concurrent.atomic.AtomicInteger();
        var backup = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var backupKey = new AtomicReference<String>();
        var backupModel = new AtomicReference<String>();
        server.createContext("/proxy/v1/chat/completions", exchange -> {
            primaryCalls.incrementAndGet();
            exchange.sendResponseHeaders(status, -1); exchange.close();
        });
        backup.createContext("/v1/chat/completions", exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("User-Agent")).isEqualTo("GYing-Movie/1.0");
            backupKey.set(exchange.getRequestHeaders().getFirst("Authorization"));
            backupModel.set(mapper.readTree(exchange.getRequestBody()).path("model").asText());
            byte[] bytes = "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"role\":\"assistant\",\"content\":\"backup-ok\"}}]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length); exchange.getResponseBody().write(bytes); exchange.close();
        });
        var fallback = new ModelApiProperties.Fallback();
        fallback.setId("backup"); fallback.setBaseUrl("http://127.0.0.1:" + backup.getAddress().getPort() + "/v1");
        fallback.setApiKey("backup-key"); properties.getChat().setFallbacks(List.of(fallback));
        server.start(); backup.start();
        try {
            for (int index = 0; index < 2; index++) assertThat(client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 3000)
                    .path("content").asText()).isEqualTo("backup-ok");
            assertThat(primaryCalls.get()).isEqualTo(1);
            assertThat(backupKey.get()).isEqualTo("Bearer backup-key");
            assertThat(backupModel.get()).isEqualTo("test-model");
        } finally { backup.stop(0); }
    }

    @ParameterizedTest
    @ValueSource(ints = {302, 400, 401, 403, 404})
    void doesNotMaskAuthenticationConfigurationOrRedirectErrors(int status) throws Exception {
        server.createContext("/proxy/v1/chat/completions", exchange -> {
            exchange.sendResponseHeaders(status, -1); exchange.close();
        });
        server.start();
        var fallback = new ModelApiProperties.Fallback();
        fallback.setBaseUrl("http://127.0.0.1:1/v1"); properties.getChat().setFallbacks(List.of(fallback));
        assertThatThrownBy(() -> client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 1000))
                .hasMessageContaining(String.valueOf(status));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CHAT_COMPLETIONS", "RESPONSES"})
    void independentBackupModelsReachChatAndResearchWithoutChangingPrimary(String format) throws Exception {
        server.createContext("/proxy/v1/chat/completions", exchange -> {
            exchange.sendResponseHeaders(503, -1); exchange.close();
        });
        var backup = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var wire = new AtomicReference<JsonNode>();
        backup.createContext("/v1/" + ("RESPONSES".equals(format) ? "responses" : "chat/completions"), exchange -> {
            wire.set(mapper.readTree(exchange.getRequestBody()));
            var response = mapper.createObjectNode();
            if ("RESPONSES".equals(format)) response.put("status", "completed").putArray("output").addObject()
                    .put("type", "message").put("role", "assistant").putArray("content").addObject()
                    .put("type", "output_text").put("text", "{}");
            else response.putArray("choices").addObject().put("finish_reason", "stop").putObject("message")
                    .put("role", "assistant").put("content", "{}");
            byte[] bytes = response.toString().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length); exchange.getResponseBody().write(bytes); exchange.close();
        });
        var fallback = new ModelApiProperties.Fallback();
        fallback.setBaseUrl("http://127.0.0.1:" + backup.getAddress().getPort() + "/v1");
        fallback.setModel("vendor/backup-model"); fallback.setApiFormat(format);
        properties.getChat().setFallbacks(List.of(fallback));
        properties.getResearch().setProvider("OPENAI"); properties.getResearch().setBaseUrl(properties.getChat().getBaseUrl());
        properties.getResearch().setModel("research-primary"); properties.getResearch().setFallbacks(List.of(fallback));
        server.start(); backup.start();
        try {
            for (String role : List.of("chat", "research")) {
                assertThat(client.chat(role, "fallback", mapper.createArrayNode(), null, mapper.createObjectNode().put("type", "object"), 256, 3000)
                        .path("content").asText()).isEqualTo("{}");
                assertThat(wire.get().path("model").asText()).isEqualTo("vendor/backup-model");
                assertThat(wire.get().has("response_format") || wire.get().has("text")).isTrue();
            }
            assertThat(properties.getChat().getModel()).isEqualTo("test-model");
            assertThat(properties.getResearch().getModel()).isEqualTo("research-primary");
        } finally { backup.stop(0); }
    }

    @Test void invalidSynchronizedBackupModelIsRejectedAtomically() throws Exception {
        var document = mapper.createObjectNode().put("version", 1);
        var chat = document.putObject("profiles").putObject("chat").put("provider", "OPENAI")
                .put("baseUrl", properties.getChat().getBaseUrl()).put("model", "test-model").put("structuredMode", "JSON_SCHEMA");
        var backup = chat.putArray("fallbacks").addObject().put("id", "backup").put("label", "备用").put("enabled", true)
                .put("baseUrl", "https://backup.example/v1").put("model", "backup-model");
        client.applySettings(document);
        assertThat(client.profile("chat").getFallbacks().get(0).getModel()).isEqualTo("backup-model");
        document.put("version", 2); backup.put("model", "invalid model");
        assertThatThrownBy(() -> client.applySettings(document)).hasMessageContaining("备用站点");
        assertThat(client.runtimeVersion()).isEqualTo(1);
        assertThat(client.profile("chat").getFallbacks().get(0).getModel()).isEqualTo("backup-model");
    }

    @Test void invalidSuccessfulResponseDoesNotSwitchSites() throws Exception {
        response("/chat/completions", "{\"error\":{\"message\":\"private\"}}");
        var fallback = new ModelApiProperties.Fallback();
        fallback.setBaseUrl("http://127.0.0.1:1/v1"); properties.getChat().setFallbacks(List.of(fallback));
        assertThatThrownBy(() -> client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 1000))
                .hasMessageContaining("响应无效").hasMessageNotContaining("private");
    }

    @Test void synchronizedProfilesRejectEmbeddingRoutesAndKeepPreviousVersionOnFailure() throws Exception {
        var document = mapper.createObjectNode().put("version", 1);
        var chat = document.putObject("profiles").putObject("chat").put("provider", "OPENAI")
                .put("baseUrl", properties.getChat().getBaseUrl()).put("model", "test-model").put("structuredMode", "JSON_SCHEMA");
        chat.putArray("fallbacks").addObject().put("id", "backup").put("label", "备用").put("enabled", true)
                .put("baseUrl", "https://backup.example/v1").put("apiKey", "backup-key");
        client.applySettings(document);
        assertThat(client.profile("chat").getFallbacks().size()).isEqualTo(1);
        document.put("version", 2);
        ((ObjectNode) document.path("profiles")).set("embedding", chat.deepCopy().put("revision", "pinned-v1"));
        assertThatThrownBy(() -> client.applySettings(document)).hasMessageContaining("向量");
        assertThat(client.runtimeVersion()).isEqualTo(1);
    }

    @Test void disabledBackupsAreNeverTriedAndExhaustedSitesStayWithinDeadline() throws Exception {
        server.createContext("/proxy/v1/chat/completions", exchange -> {
            exchange.sendResponseHeaders(503, -1); exchange.close();
        });
        server.start();
        var fallback = new ModelApiProperties.Fallback();
        fallback.setEnabled(false); fallback.setBaseUrl("http://127.0.0.1:1/v1");
        properties.getChat().setFallbacks(List.of(fallback));
        assertThatThrownBy(() -> client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 1000)).hasMessageContaining("503");
        fallback.setEnabled(true);
        long started = System.nanoTime();
        assertThatThrownBy(() -> client.chat("chat", "fallback", mapper.createArrayNode(), null, null, 256, 500))
                .hasMessageContaining("所有模型站点");
        assertThat(java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isLessThan(1500);
    }

    @Test void responsesOnlySitesPreserveToolCallIdsAndReuseDetectedProtocol() throws Exception {
        var chatCalls = new java.util.concurrent.atomic.AtomicInteger();
        var responsesCalls = new java.util.concurrent.atomic.AtomicInteger();
        var wire = new AtomicReference<ObjectNode>();
        server.createContext("/proxy/v1/chat/completions", exchange -> {
            chatCalls.incrementAndGet();
            byte[] bytes = "{\"error\":{\"message\":\"Only /v1/responses is supported; use it instead of /v1/chat/completions\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(400, bytes.length); exchange.getResponseBody().write(bytes); exchange.close();
        });
        server.createContext("/proxy/v1/responses", exchange -> {
            int round = responsesCalls.incrementAndGet();
            wire.set((ObjectNode) mapper.readTree(exchange.getRequestBody()));
            var response = mapper.createObjectNode().put("status", "completed").putNull("error");
            if (round == 1) response.putArray("output").addObject().put("type", "function_call").put("call_id", "call_one")
                    .put("name", "listFiles").put("arguments", "{\"path\":\".\"}");
            else response.putArray("output").addObject().put("type", "message").put("role", "assistant")
                    .putArray("content").addObject().put("type", "output_text").put("text", "ok");
            byte[] bytes = response.toString().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length); exchange.getResponseBody().write(bytes); exchange.close();
        });
        server.start();
        var messages = mapper.createArrayNode().addObject().put("role", "user").put("content", "List files");
        var history = mapper.createArrayNode().add(messages);
        var tools = mapper.createArrayNode();
        tools.addObject().put("type", "function").putObject("function").put("name", "listFiles")
                .put("description", "List files").putObject("parameters").put("type", "object");
        var first = client.chat("chat", "fallback", history, tools, null, 256, 3000);
        assertThat(first.path("tool_calls").get(0).path("id").asText()).isEqualTo("call_one");
        assertThat(wire.get().path("store").asBoolean(true)).isFalse();
        assertThat(wire.get().path("tools").get(0).path("name").asText()).isEqualTo("listFiles");
        history.add(first);
        history.addObject().put("role", "tool").put("tool_call_id", "call_one").put("content", "{}");
        assertThat(client.chat("chat", "fallback", history, null, null, 256, 3000).path("content").asText()).isEqualTo("ok");
        assertThat(chatCalls.get()).isEqualTo(1);
        assertThat(responsesCalls.get()).isEqualTo(2);
        assertThat(wire.get().path("input").get(1).path("type").asText()).isEqualTo("function_call");
        assertThat(wire.get().path("input").get(2).path("call_id").asText()).isEqualTo("call_one");
        assertThat(wire.get().path("input").get(2).path("type").asText()).isEqualTo("function_call_output");
    }

    @Test void responsesStructuredFormatPreservesSchemaAndRejectsIncompleteOrRefusal() throws Exception {
        var chat = mapper.createObjectNode().put("model", "test-model").put("max_tokens", 768);
        chat.putArray("messages").addObject().put("role", "user").put("content", "JSON");
        chat.putObject("response_format").put("type", "json_schema").putObject("json_schema")
                .put("name", "fixture").put("strict", true).putObject("schema").put("type", "object");
        var wire = ResponsesProtocol.request(chat);
        assertThat(wire.path("max_output_tokens").asInt()).isEqualTo(768);
        assertThat(wire.path("text").path("format").path("type").asText()).isEqualTo("json_schema");
        assertThat(wire.has("temperature")).isFalse();
        assertThatThrownBy(() -> ResponsesProtocol.response(mapper.createObjectNode().put("status", "incomplete")))
                .hasMessageContaining("截断");
        var refusal = mapper.createObjectNode().put("status", "completed");
        refusal.putArray("output").addObject().put("type", "message").put("role", "assistant").putArray("content")
                .addObject().put("type", "refusal").put("refusal", "private");
        assertThatThrownBy(() -> ResponsesProtocol.response(refusal)).hasMessageNotContaining("private");
    }
}
