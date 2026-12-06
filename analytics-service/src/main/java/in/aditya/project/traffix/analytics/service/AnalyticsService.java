package in.aditya.project.traffix.analytics.service;

import in.aditya.project.traffix.analytics.model.AnalyticsSummary;
import in.aditya.project.traffix.analytics.model.RequestEvent;
import in.aditya.project.traffix.analytics.model.RequestEventDocument;
import in.aditya.project.traffix.analytics.repository.RequestEventRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
public class AnalyticsService {

    static final int MAX_EVENTS = 200000;
    public static final int MAX_HOURS = 24 * 30;

    private final RequestEventRepository repository;
    private final MongoTemplate mongoTemplate;

    public AnalyticsService(RequestEventRepository repository, MongoTemplate mongoTemplate) {
        this.repository = repository;
        this.mongoTemplate = mongoTemplate;
    }

    // Stores one gateway event. Requests that matched no route have no tenant and are ignored.
    public void record(RequestEvent event) {
        if(event == null || event.getEventId() == null || event.getOrganizationId() == null
                || event.getRouteId() == null) {
            return;
        }
        RequestEventDocument document = new RequestEventDocument();
        document.setEventId(event.getEventId());
        document.setOrganizationId(event.getOrganizationId());
        document.setRouteId(event.getRouteId());
        document.setMethod(event.getMethod());
        document.setOutcome(event.getOutcome());
        document.setStatusCode(event.getStatusCode());
        document.setRateLimited(event.isRateLimited());
        document.setDurationMs(event.getDurationMs());
        document.setOccurredAt(parse(event.getOccurredAt()));
        repository.save(document);
    }

    public AnalyticsSummary summary(Long organizationId, int hours) {
        int window = Math.max(1, Math.min(hours, MAX_HOURS));
        Instant to = Instant.now();
        Instant from = to.minus(Duration.ofHours(window));

        Criteria criteria = Criteria.where("occurredAt").gte(from);
        if(organizationId != null) {
            criteria = criteria.and("organizationId").is(organizationId);
        }
        Query query = new Query(criteria).with(Sort.by(Sort.Direction.DESC, "occurredAt")).limit(MAX_EVENTS + 1);

        List<RequestEventDocument> events = mongoTemplate.find(query, RequestEventDocument.class);
        boolean truncated = events.size() > MAX_EVENTS;
        if(truncated) {
            events = events.subList(0, MAX_EVENTS);
        }
        return StatsCalculator.compute(events, from, to, window, truncated);
    }

    private Instant parse(String value) {
        try {
            return value == null ? Instant.now() : Instant.parse(value);
        }
        catch(Exception exception) {
            return Instant.now();
        }
    }
}
