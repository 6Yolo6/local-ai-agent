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
    }
}
