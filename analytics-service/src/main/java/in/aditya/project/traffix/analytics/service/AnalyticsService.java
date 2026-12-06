package in.aditya.project.traffix.analytics.service;

import in.aditya.project.traffix.analytics.model.RequestEvent;
import in.aditya.project.traffix.analytics.model.RouteStats;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

// In-memory aggregation per organization and route. Counters reset when the service restarts.

@Service
public class AnalyticsService {

    private static class Counters {
        final LongAdder total = new LongAdder();
        final LongAdder rateLimited = new LongAdder();
        final LongAdder serverErrors = new LongAdder();
        final LongAdder durationSum = new LongAdder();
        volatile long maxDuration;
        final Map<String, LongAdder> outcomes = new ConcurrentHashMap<String, LongAdder>();
    }

    private final Map<String, Counters> byRoute = new ConcurrentHashMap<String, Counters>();

    public void record(RequestEvent event) {
        if(event == null || event.getOrganizationId() == null || event.getRouteId() == null) {
            return; // requests that matched no route have no tenant to attribute to
        }
        Counters counters = byRoute.computeIfAbsent(key(event.getOrganizationId(), event.getRouteId()),
                k -> new Counters());

        counters.total.increment();
        if(event.isRateLimited()) {
            counters.rateLimited.increment();
        }
        if(event.getStatusCode() >= 500) {
            counters.serverErrors.increment();
        }
        counters.durationSum.add(event.getDurationMs());
        synchronized(counters) {
            counters.maxDuration = Math.max(counters.maxDuration, event.getDurationMs());
        }
        String outcome = event.getOutcome() == null ? "UNKNOWN" : event.getOutcome();
        counters.outcomes.computeIfAbsent(outcome, k -> new LongAdder()).increment();
    }

    // organizationId == null returns every tenant (platform admin view)
    public List<RouteStats> stats(Long organizationId) {
        List<RouteStats> result = new ArrayList<RouteStats>();
        for(Map.Entry<String, Counters> entry : byRoute.entrySet()) {
            String[] parts = entry.getKey().split(":", 2);
            Long orgId = Long.valueOf(parts[0]);
            if(organizationId != null && !organizationId.equals(orgId)) {
                continue;
            }
            Counters c = entry.getValue();
            long total = c.total.sum();
            Map<String, Long> outcomes = new TreeMap<String, Long>();
            for(Map.Entry<String, LongAdder> outcome : c.outcomes.entrySet()) {
                outcomes.put(outcome.getKey(), outcome.getValue().sum());
            }
            result.add(new RouteStats(orgId, parts[1], total, c.rateLimited.sum(), c.serverErrors.sum(),
                    total == 0 ? 0 : (double) c.durationSum.sum() / total, c.maxDuration, outcomes));
        }
        result.sort(Comparator.comparing(RouteStats::getOrganizationId)
                .thenComparing(RouteStats::getRouteId));
        return result;
    }

    private String key(Long organizationId, String routeId) {
        return organizationId + ":" + routeId;
    }
}
