package in.aditya.project.traffix.analytics.service;

import in.aditya.project.traffix.analytics.model.AnalyticsSummary;
import in.aditya.project.traffix.analytics.model.RouteStats;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AnalysisServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private AnalyticsService analytics() {
        AnalyticsService analytics = mock(AnalyticsService.class);
        Instant now = Instant.now();
        RouteStats route = new RouteStats(1L, "orders", 10, 7, 1, 1, 1, 12.5, 40, 90,
                Collections.<String, Long>singletonMap("PROXIED", 7L));
        when(analytics.summary(eq(1L), anyInt())).thenReturn(new AnalyticsSummary(now.minusSeconds(3600), now, 24,
                10, 7, 1, 1, 1, 12.5, 40, Collections.singletonList(route), Collections.emptyList(), false));
        return analytics;
    }

    @Test
    void callsClaudeWithAggregatesOnlyAndCachesTheReport() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ClaudeClient claude = new ClaudeClient(builder, "test-key", "claude-test", "http://anthropic.local");
        server.expect(requestTo("http://anthropic.local/v1/messages"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-api-key", "test-key"))
                .andExpect(jsonPath("$.model").value("claude-test"))
                .andExpect(jsonPath("$.messages[0].content").value(org.hamcrest.Matchers.containsString("orders")))
                .andRespond(withSuccess("{\"content\":[{\"type\":\"text\",\"text\":\"All healthy.\"}]}",
                        MediaType.APPLICATION_JSON));

        AnalysisService service = new AnalysisService(analytics(), claude, mapper, 300);

        Map<String, Object> first = service.analyze(1L, 24);
        assertEquals("All healthy.", first.get("report"));
        assertEquals(false, first.get("cached"));

        Map<String, Object> second = service.analyze(1L, 24); // served from cache, no second HTTP call
        assertEquals(true, second.get("cached"));
        server.verify();
    }

    @Test
    void promptContainsNoClientIdentifiers() {
        AnalysisService service = new AnalysisService(analytics(),
                new ClaudeClient(RestClient.builder(), "k", "m", "http://x"), mapper, 300);
        String prompt = service.promptData(analytics().summary(1L, 24));
        assertTrue(prompt.contains("\"routeId\":\"orders\""));
        assertFalse(prompt.toLowerCase().contains("ip"));
    }

    @Test
    void reportsUnavailableWhenNoApiKey() {
        AnalysisService service = new AnalysisService(analytics(),
                new ClaudeClient(RestClient.builder(), "", "m", "http://x"), mapper, 300);
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> service.analyze(1L, 24));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, e.getStatusCode());
    }

    @Test
    void mapsUpstreamFailureToBadGateway() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://anthropic.local/v1/messages"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withServerError());
        AnalysisService service = new AnalysisService(analytics(),
                new ClaudeClient(builder, "k", "m", "http://anthropic.local"), mapper, 300);

        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> service.analyze(1L, 24));
        assertEquals(HttpStatus.BAD_GATEWAY, e.getStatusCode());
    }
}
