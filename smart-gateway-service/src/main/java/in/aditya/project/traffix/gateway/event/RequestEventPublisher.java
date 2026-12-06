package in.aditya.project.traffix.gateway.event;

import in.aditya.project.traffix.gateway.dto.responseDto.GatewayRoute;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// Publishes one event per handled request for the analytics service. Never fails the request.

@Component
public class RequestEventPublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String topic;

    public RequestEventPublisher(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper,
                                 @Value("${gateway.kafka.request-topic}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    public void publish(GatewayRoute route, String method, String path, String outcome, int statusCode,
                        boolean rateLimited, long durationMs, String correlationId) {
        try {
            Map<String, Object> event = new LinkedHashMap<String, Object>();
            event.put("eventId", UUID.randomUUID().toString());
            event.put("organizationId", route == null ? null : route.getOrganizationId());
            event.put("routeId", route == null ? null : route.getRouteId());
            event.put("method", method);
            event.put("path", path);
            event.put("outcome", outcome);
            event.put("statusCode", statusCode);
            event.put("rateLimited", rateLimited);
            event.put("durationMs", durationMs);
            event.put("correlationId", correlationId);
            event.put("occurredAt", Instant.now().toString());

            String key = route == null ? "unrouted" : route.getOrganizationId() + ":" + route.getRouteId();
            kafkaTemplate.send(topic, key, objectMapper.writeValueAsString(event));
        }
        catch(Exception exception) {
            // analytics must never affect request handling
        }
    }
}
