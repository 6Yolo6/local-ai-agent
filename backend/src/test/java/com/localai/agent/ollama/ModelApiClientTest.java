package com.localai.agent.ollama;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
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
        var response = mapper.createObjectNode();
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
}
