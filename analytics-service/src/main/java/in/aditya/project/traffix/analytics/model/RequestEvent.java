package in.aditya.project.traffix.analytics.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// One handled gateway request, as published by smart-gateway-service.
@Getter
@Setter
@NoArgsConstructor
public class RequestEvent {

    private String eventId;
    private Long organizationId;
    private String routeId;
    private String method;
    private String path;
    private String outcome;
    private int statusCode;
    private boolean rateLimited;
    private long durationMs;
    private String correlationId;
    private String occurredAt;
}
