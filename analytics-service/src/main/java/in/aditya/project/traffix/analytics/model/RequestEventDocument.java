package in.aditya.project.traffix.analytics.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

// One stored gateway request. The Kafka eventId is the primary key, so a redelivered event
// overwrites itself instead of being counted twice. Documents expire through the TTL index.
@Getter
@Setter
@NoArgsConstructor
@Document("request_events")
@CompoundIndex(name = "org_time", def = "{'organizationId': 1, 'occurredAt': -1}")
public class RequestEventDocument {

    @Id
    private String eventId;
    private Long organizationId;
    private String routeId;
    private String method;
    private String outcome;
    private int statusCode;
    private boolean rateLimited;
    private long durationMs;

    @Indexed(name = "ttl_occurred_at", expireAfter = "${analytics.retention-days:30}d")
    private Instant occurredAt;
}
