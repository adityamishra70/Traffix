package in.aditya.project.traffix.analytics.service;

import in.aditya.project.traffix.analytics.model.*;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

// Pure aggregation over stored events, kept free of Mongo so it can be unit-tested.
public final class StatsCalculator {

    private StatsCalculator() { }

    private static class Acc {
        long total, ok, client, server, limited, sum, max;
        List<Long> durations = new ArrayList<Long>();
        Map<String, Long> outcomes = new TreeMap<String, Long>();

        void add(RequestEventDocument e) {
            total++;
            // 429 from the rate limiter is counted separately, not as a generic client error
            if(e.isRateLimited()) {
                limited++;
            }
            else if(e.getStatusCode() >= 500) {
                server++;
            }
            else if(e.getStatusCode() >= 400) {
                client++;
            }
            else {
                ok++;
            }
            sum += e.getDurationMs();
            max = Math.max(max, e.getDurationMs());
            durations.add(e.getDurationMs());
            String outcome = e.getOutcome() == null ? "UNKNOWN" : e.getOutcome();
            Long current = outcomes.get(outcome);
            outcomes.put(outcome, current == null ? 1L : current + 1);
        }

        double avg() { return total == 0 ? 0 : Math.round(sum * 10.0 / total) / 10.0; }

        long p95() {
            if(durations.isEmpty()) {
                return 0;
            }
            Collections.sort(durations);
            return durations.get((int) Math.ceil(durations.size() * 0.95) - 1);
        }
    }

    public static AnalyticsSummary compute(List<RequestEventDocument> events, Instant from, Instant to,
                                           int hours, boolean truncated) {
        Acc overall = new Acc();
        Map<String, Acc> perRoute = new TreeMap<String, Acc>();
        Map<String, Long> routeOrg = new HashMap<String, Long>();

        Duration bucket = hours <= 24 ? Duration.ofHours(1) : Duration.ofDays(1);
        long bucketMs = bucket.toMillis();
        long firstBucket = (from.toEpochMilli() / bucketMs) * bucketMs;
        long lastBucket = (to.toEpochMilli() / bucketMs) * bucketMs;
        Map<Long, long[]> timeline = new TreeMap<Long, long[]>();
        for(long t = firstBucket; t <= lastBucket; t += bucketMs) {
            timeline.put(t, new long[3]);
        }

        for(RequestEventDocument e : events) {
            overall.add(e);
            String key = e.getOrganizationId() + ":" + e.getRouteId();
            Acc acc = perRoute.get(key);
            if(acc == null) {
                acc = new Acc();
                perRoute.put(key, acc);
                routeOrg.put(key, e.getOrganizationId());
            }
            acc.add(e);

            if(e.getOccurredAt() != null) {
                long[] slot = timeline.get((e.getOccurredAt().toEpochMilli() / bucketMs) * bucketMs);
                if(slot != null) {
                    slot[0]++;
                    if(!e.isRateLimited() && e.getStatusCode() >= 500) {
                        slot[1]++;
                    }
                    if(e.isRateLimited()) {
                        slot[2]++;
                    }
                }
            }
        }

        List<RouteStats> routes = new ArrayList<RouteStats>();
        for(Map.Entry<String, Acc> entry : perRoute.entrySet()) {
            Acc a = entry.getValue();
            String routeId = entry.getKey().substring(entry.getKey().indexOf(':') + 1);
            routes.add(new RouteStats(routeOrg.get(entry.getKey()), routeId, a.total, a.ok, a.client, a.server,
                    a.limited, a.avg(), a.p95(), a.max, a.outcomes));
        }
        Collections.sort(routes, new Comparator<RouteStats>() {
            @Override
            public int compare(RouteStats x, RouteStats y) {
                return Long.compare(y.getTotalRequests(), x.getTotalRequests());
            }
        });

        List<TimelinePoint> points = new ArrayList<TimelinePoint>();
        for(Map.Entry<Long, long[]> entry : timeline.entrySet()) {
            points.add(new TimelinePoint(Instant.ofEpochMilli(entry.getKey()), entry.getValue()[0],
                    entry.getValue()[1], entry.getValue()[2]));
        }

        return new AnalyticsSummary(from, to, hours, overall.total, overall.ok, overall.client, overall.server,
                overall.limited, overall.avg(), overall.p95(), routes, points, truncated);
    }
}
