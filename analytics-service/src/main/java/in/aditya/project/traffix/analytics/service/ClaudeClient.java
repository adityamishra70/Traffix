package in.aditya.project.traffix.analytics.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Minimal client for the Anthropic Messages API (text in, text out).
@Component
public class ClaudeClient {

    private final RestClient restClient;
    private final String apiKey;
    private final String model;

    public ClaudeClient(RestClient.Builder builder,
                        @Value("${analytics.ai.api-key:}") String apiKey,
                        @Value("${analytics.ai.model}") String model,
                        @Value("${analytics.ai.base-url}") String baseUrl) {
        // timeouts come from spring.http.client.* in application.properties
        this.restClient = builder.baseUrl(baseUrl).build();
        this.apiKey = apiKey;
        this.model = model;
    }

    public boolean isConfigured() {
        return apiKey != null && !apiKey.trim().isEmpty();
    }

    public String complete(String system, String user, int maxTokens) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("model", model);
        body.put("max_tokens", maxTokens);
        body.put("system", system);
        body.put("messages", List.of(Map.of("role", "user", "content", user)));

        JsonNode response = restClient.post()
                .uri("/v1/messages")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .body(body)
                .retrieve()
                .body(JsonNode.class);

        StringBuilder text = new StringBuilder();
        if(response != null) {
            for(JsonNode block : response.path("content")) {
                if("text".equals(block.path("type").asString())) {
                    text.append(block.path("text").asString());
                }
            }
        }
        return text.toString().trim();
    }
}
