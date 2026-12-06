package in.aditya.project.traffix.analytics.service;

import in.aditya.project.traffix.analytics.model.AnalyticsSummary;
import in.aditya.project.traffix.analytics.model.RequestEventDocument;
import in.aditya.project.traffix.analytics.model.RouteStats;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StatsCalculatorTest {

    private final Instant to = Instant.parse("2026-12-06T12:30:00Z");
    private final Instant from = to.minus(24, ChronoUnit.HOURS);

    private RequestEventDocument event(String route, String outcome, int status, long ms, boolean limited,
                                       Instant at) {
        RequestEventDocument e = new RequestEventDocument();
        e.setOrganizationId(1L);
        e.setRouteId(route);
        e.setOutcome(outcome);
        e.setStatusCode(status);
        e.setDurationMs(ms);
        e.setRateLimited(limited);
        e.setOccurredAt(at);
        return e;
    }

    @Test
    void classifiesAndAggregatesPerRoute() {
        Instant t = to.minus(10, ChronoUnit.MINUTES);
        List<RequestEventDocument> events = new ArrayList<RequestEventDocument>();
        events.add(event("orders", "PROXIED", 200, 10, false, t));
        events.add(event("orders", "PROXIED", 404, 20, false, t));
        events.add(event("orders", "RATE_LIMITED", 429, 1, true, t));
        events.add(event("orders", "TARGET_TIMEOUT", 504, 500, false, t));
        events.add(event("users", "PROXIED", 200, 30, false, t));

        AnalyticsSummary summary = StatsCalculator.compute(events, from, to, 24, false);

        assertEquals(5, summary.getTotalRequests());
        assertEquals(2, summary.getSuccessful());
        assertEquals(1, summary.getClientErrors());
        assertEquals(1, summary.getServerErrors());
        assertEquals(1, summary.getRateLimited());

        RouteStats orders = summary.getRoutes().get(0); // busiest first
        assertEquals("orders", orders.getRouteId());
        assertEquals(4, orders.getTotalRequests());
        assertEquals(500, orders.getMaxDurationMs());
        assertEquals(500, orders.getP95DurationMs());
        assertEquals(1L, orders.getOutcomes().get("TARGET_TIMEOUT"));
    }

    @Test
    void timelineHasAnEntryPerHourEvenWhenEmpty() {
        AnalyticsSummary summary = StatsCalculator.compute(Collections.<RequestEventDocument>emptyList(),
                from, to, 24, false);

        assertEquals(0, summary.getTotalRequests());
        assertEquals(25, summary.getTimeline().size());
        assertEquals(0, summary.getP95DurationMs());
    }

    @Test
    void timelineCountsEventsInTheirHour() {
        Instant inLastHour = Instant.parse("2026-12-06T12:10:00Z");
        List<RequestEventDocument> events = new ArrayList<RequestEventDocument>();
        events.add(event("a", "PROXIED", 200, 5, false, inLastHour));
        events.add(event("a", "TARGET_ERROR", 502, 5, false, inLastHour));

        AnalyticsSummary summary = StatsCalculator.compute(events, from, to, 24, false);
        var last = summary.getTimeline().get(summary.getTimeline().size() - 1);

        assertEquals(2, last.getRequests());
        assertEquals(1, last.getServerErrors());
    }

    @Test
    void usesDailyBucketsForLongRanges() {
        AnalyticsSummary summary = StatsCalculator.compute(Collections.<RequestEventDocument>emptyList(),
                to.minus(7, ChronoUnit.DAYS), to, 168, false);
        assertEquals(8, summary.getTimeline().size());
    }
}
