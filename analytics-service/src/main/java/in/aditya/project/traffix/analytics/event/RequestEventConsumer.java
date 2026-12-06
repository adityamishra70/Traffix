package in.aditya.project.traffix.analytics.event;

import in.aditya.project.traffix.analytics.model.RequestEvent;
import in.aditya.project.traffix.analytics.service.AnalyticsService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class RequestEventConsumer {

    private final AnalyticsService analyticsService;
    private final ObjectMapper objectMapper;

    public RequestEventConsumer(AnalyticsService analyticsService, ObjectMapper objectMapper) {
        this.analyticsService = analyticsService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${gateway.kafka.request-topic}", groupId = "${analytics.kafka.group}")
    public void onRequest(String payload) {
        RequestEvent event;
        try {
            event = objectMapper.readValue(payload, RequestEvent.class);
        }
        catch(Exception exception) {
            return; // a malformed event can never succeed, so skip it instead of blocking the partition
        }
        // storage errors propagate so Kafka retries the record instead of silently losing it
        analyticsService.record(event);
    }
}
