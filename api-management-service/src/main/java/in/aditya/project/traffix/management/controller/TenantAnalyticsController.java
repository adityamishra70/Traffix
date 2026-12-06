package in.aditya.project.traffix.management.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;

// Lets the control-plane UI reach analytics-service through its own origin (no CORS, one base URL).
// The caller's JWT is forwarded unchanged; analytics-service derives the tenant from it, so a tenant
// admin can only ever read their own organization's data.
@RestController
@RequestMapping("/api/tenant/analytics")
public class TenantAnalyticsController {

    private final RestClient restClient;

    public TenantAnalyticsController(@Value("${analytics.base-url:http://localhost:8082}") String baseUrl) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(100)); // AI reports can take a while
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    @GetMapping("/summary")
    public ResponseEntity<String> summary(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
                                          @RequestParam(defaultValue = "24") int hours) {
        return forward(org.springframework.http.HttpMethod.GET, "/api/analytics/summary?hours=" + hours, authorization);
    }

    @PostMapping("/analyze")
    public ResponseEntity<String> analyze(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
                                          @RequestParam(defaultValue = "24") int hours) {
        return forward(org.springframework.http.HttpMethod.POST, "/api/analytics/analyze?hours=" + hours, authorization);
    }

    private ResponseEntity<String> forward(org.springframework.http.HttpMethod method, String uri, String authorization) {
        try {
            return restClient.method(method)
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .exchange((request, response) -> ResponseEntity.status(response.getStatusCode())
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(new String(response.getBody().readAllBytes(),
                                    java.nio.charset.StandardCharsets.UTF_8)));
        }
        catch(RestClientException exception) {
            return ResponseEntity.status(503).contentType(MediaType.APPLICATION_JSON)
                    .body("{\"message\":\"Analytics service is unavailable\"}");
        }
    }
}
