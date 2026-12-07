package com.localai.agent.ollama;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ModelSettingsSyncTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private com.fasterxml.jackson.databind.node.ObjectNode settings(String provider, String base) {
        var document = mapper.createObjectNode().put("version", 1);
        document.putObject("profiles").putObject("chat").put("provider", provider).put("baseUrl", base)
                .put("model", "fixture-model").put("apiKey", "fixture-key").put("structuredMode", "JSON_SCHEMA");
        return document;
    }
    @Test void runtimeProfilesAreAppliedTogetherAndUnconfiguredRolesKeepEnvironmentDefaults() throws Exception {
        var properties = new ModelApiProperties(); properties.getEmbedding().setModel("environment-embedding");
        var client = new ModelApiClient(properties);
        client.applySettings(settings("OPENAI", "https://api.example/v1"));
        assertThat(client.runtimeVersion()).isEqualTo(1);
        assertThat(client.profile("chat").getModel()).isEqualTo("fixture-model");
        assertThat(client.profile("research").getApiKey()).isEmpty();
        assertThat(client.profile("research").getProvider()).isEmpty();
        assertThat(client.profile("embedding").getModel()).isEqualTo("environment-embedding");
        assertThat(properties.getChat().getProvider()).isEmpty();
    }
    @Test void invalidSyncDoesNotPartiallyApplyOrAcknowledge() throws Exception {
        var client = new ModelApiClient(new ModelApiProperties());
        var document = settings("OPENAI", "https://api.example/v1");
        document.with("profiles").putObject("embedding").put("provider", "OPENAI").put("baseUrl", "https://api.example/v1")
                .put("model", "vectors").put("structuredMode", "JSON_SCHEMA");
        assertThatThrownBy(() -> client.applySettings(document)).isInstanceOf(IOException.class);
        assertThat(client.runtimeVersion()).isZero();
        assertThat(client.profile("chat").getProvider()).isEmpty();
    }
    @Test void arbitraryHttpCredentialUrlsAndRemoteOllamaAreRejected() {
        var client = new ModelApiClient(new ModelApiProperties());
        for (String base : java.util.List.of("http://api.example/v1", "https://user:fixture-secret@api.example/v1", "https://api.example/v1?key=secret"))
            assertThatThrownBy(() -> client.applySettings(settings("OPENAI", base))).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> client.applySettings(settings("OLLAMA", "https://api.example"))).isInstanceOf(IOException.class);
    }
}
