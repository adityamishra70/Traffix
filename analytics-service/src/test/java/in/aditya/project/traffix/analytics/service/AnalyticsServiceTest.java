package in.aditya.project.traffix.analytics.service;

import in.aditya.project.traffix.analytics.model.RequestEvent;
import in.aditya.project.traffix.analytics.model.RouteStats;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AnalyticsServiceTest {

    private RequestEvent event(Long org, String route, String outcome, int status, long ms, boolean limited) {
        RequestEvent e = new RequestEvent();
        e.setOrganizationId(org);
        e.setRouteId(route);
        e.setOutcome(outcome);
        e.setStatusCode(status);
        e.setDurationMs(ms);
        e.setRateLimited(limited);
        return e;
    }

    @Test
    void aggregatesPerRoute() {
        AnalyticsService service = new AnalyticsService();
        service.record(event(1L, "orders", "PROXIED", 200, 10, false));
        service.record(event(1L, "orders", "RATE_LIMITED", 429, 30, true));
        service.record(event(1L, "orders", "TARGET_TIMEOUT", 504, 50, false));
        service.record(event(2L, "users", "PROXIED", 200, 5, false));
        service.record(event(null, null, "ROUTE_NOT_FOUND", 404, 1, false)); // ignored

        List<RouteStats> all = service.stats(null);
        assertEquals(2, all.size());

        RouteStats orders = service.stats(1L).get(0);
        assertEquals(3, orders.getTotalRequests());
        assertEquals(1, orders.getRateLimitedRequests());
        assertEquals(1, orders.getServerErrors());
        assertEquals(30.0, orders.getAverageDurationMs(), 0.001);
        assertEquals(50, orders.getMaxDurationMs());
        assertEquals(1L, orders.getOutcomes().get("PROXIED"));
    }

    @Test
    void tenantViewIsIsolated() {
        AnalyticsService service = new AnalyticsService();
        service.record(event(1L, "a", "PROXIED", 200, 1, false));
        service.record(event(2L, "b", "PROXIED", 200, 1, false));

        assertEquals(1, service.stats(2L).size());
        assertEquals("b", service.stats(2L).get(0).getRouteId());
        assertTrue(service.stats(3L).isEmpty());
    }
}
