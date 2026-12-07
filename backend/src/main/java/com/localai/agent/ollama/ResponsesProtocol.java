package com.localai.agent.ollama;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

final class ResponsesProtocol {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    static ObjectNode request(JsonNode chat) {
        var result = MAPPER.createObjectNode().put("model", chat.path("model").asText())
                .put("stream", false).put("store", false).put("max_output_tokens", chat.path("max_tokens").asInt(768));
        var input = result.putArray("input");
        for (var message : chat.path("messages")) {
            String role = message.path("role").asText();
            if ("tool".equals(role)) {
                input.addObject().put("type", "function_call_output").put("call_id", message.path("tool_call_id").asText())
                        .put("output", message.path("content").asText());
            } else {
                if (!message.path("content").asText().isBlank()) input.addObject().put("role", role).put("content", message.path("content").asText());
                for (var call : message.path("tool_calls")) input.addObject().put("type", "function_call")
                        .put("call_id", call.path("id").asText()).put("name", call.path("function").path("name").asText())
                        .put("arguments", call.path("function").path("arguments").asText());
            }
        }
        if (chat.path("tools").isArray()) {
            var tools = result.putArray("tools");
            for (var tool : chat.path("tools")) {
                var definition = (ObjectNode) tool.path("function").deepCopy();
                definition.put("type", "function").put("strict", false);
                tools.add(definition);
            }
        }
        var original = chat.path("response_format");
        if ("json_schema".equals(original.path("type").asText())) {
            var format = (ObjectNode) original.path("json_schema").deepCopy();
            format.put("type", "json_schema"); result.putObject("text").set("format", format);
        } else if ("json_object".equals(original.path("type").asText())) result.putObject("text").putObject("format").put("type", "json_object");
        return result;
    }

    static ObjectNode response(JsonNode response) throws OllamaService.OllamaException {
        if (!"completed".equals(response.path("status").asText()) || !response.path("output").isArray())
            throw new OllamaService.OllamaException("MODEL_OUTPUT_TRUNCATED", "Responses 模型回答未完成或被截断");
        var normalized = MAPPER.createObjectNode();
        var choice = normalized.putArray("choices").addObject().put("finish_reason", "stop");
        var message = choice.putObject("message").put("role", "assistant");
        var content = new StringBuilder();
        for (var item : response.path("output")) {
            if ("function_call".equals(item.path("type").asText())) {
                choice.put("finish_reason", "tool_calls");
                var calls = message.withArray("tool_calls");
                calls.addObject().put("id", item.path("call_id").asText()).put("type", "function")
                        .putObject("function").put("name", item.path("name").asText()).set("arguments", item.path("arguments"));
            } else if ("message".equals(item.path("type").asText())) {
                if (!"assistant".equals(item.path("role").asText())) throw new OllamaService.OllamaException("MODEL_RESPONSE_INVALID", "Responses 消息角色无效");
                for (var part : item.path("content")) {
                    if (!"output_text".equals(part.path("type").asText()) || !part.path("text").isTextual())
                        throw new OllamaService.OllamaException("MODEL_RESPONSE_INVALID", "Responses 模型输出无效或被拒绝");
                    content.append(part.path("text").asText());
                }
            }
        }
        message.put("content", content.toString());
        if (content.isEmpty() && !message.has("tool_calls")) throw new OllamaService.OllamaException("MODEL_RESPONSE_INVALID", "Responses 模型返回空消息");
        return normalized;
    }

    static boolean required(JsonNode error) {
        String message = (error.path("error").path("message").asText() + error.path("message").asText()
                + error.path("error").asText()).toLowerCase(java.util.Locale.ROOT);
        return message.contains("/responses") && message.contains("chat/completions")
                && (message.contains("only") || message.contains("use") || message.contains("请") || message.contains("仅"));
    }
}
