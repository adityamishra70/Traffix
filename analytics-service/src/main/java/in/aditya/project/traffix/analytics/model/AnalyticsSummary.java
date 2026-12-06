package in.aditya.project.traffix.analytics.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.Instant;
import java.util.List;

@Getter
@AllArgsConstructor
public class AnalyticsSummary {

    private Instant from;
    private Instant to;
    private int hours;
    private long totalRequests;
    private long successful;
    private long clientErrors;
    private long serverErrors;
    private long rateLimited;
    private double averageDurationMs;
    private long p95DurationMs;
    private List<RouteStats> routes;
    private List<TimelinePoint> timeline;
    // true when the query hit the safety cap and older events in the range were not counted
    private boolean truncated;
}
