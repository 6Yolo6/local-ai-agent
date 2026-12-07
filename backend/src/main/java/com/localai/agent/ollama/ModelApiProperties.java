package com.localai.agent.ollama;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "local-ai.models")
public class ModelApiProperties {
    private Profile chat = new Profile();
    private Profile research = new Profile();
    private Profile embedding = new Profile();

    @Data
    public static class Profile {
        private String provider = "";
        private String baseUrl = "";
        private String model = "";
        @lombok.ToString.Exclude
        private String apiKey = "";
        @lombok.ToString.Exclude
        private String apiKeyFile = "";
        private String revision = "";
        private String structuredMode = "JSON_SCHEMA";
        private String apiFormat = "AUTO";
        private java.util.List<Fallback> fallbacks = java.util.List.of();
    }

    @Data
    public static class Fallback {
        private String id = "";
        private String label = "";
        private String baseUrl = "";
        private String model = "";
        private boolean enabled = true;
        private String apiFormat = "AUTO";
        @lombok.ToString.Exclude
        private String apiKey = "";
    }
}
