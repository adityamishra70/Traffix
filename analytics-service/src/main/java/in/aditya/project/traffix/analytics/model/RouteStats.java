package in.aditya.project.traffix.analytics.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Map;

@Getter
@AllArgsConstructor
public class RouteStats {

    private Long organizationId;
    private String routeId;
    private long totalRequests;
    private long successful;
    private long clientErrors;
    private long serverErrors;
    private long rateLimitedRequests;
    private double averageDurationMs;
    private long p95DurationMs;
    private long maxDurationMs;
    private Map<String, Long> outcomes;
}
