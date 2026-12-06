package in.aditya.project.traffix.gateway.service;

import in.aditya.project.traffix.gateway.dto.responseDto.GatewayRoute;
import in.aditya.project.traffix.gateway.dto.responseDto.HeaderRule;
import in.aditya.project.traffix.gateway.exception.GatewayPolicyException;
import in.aditya.project.traffix.gateway.model.CompiledRoute;
import in.aditya.project.traffix.gateway.model.StoredResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.*;

// Forwards a request to the route's target and applies the route's header rules.

@Service
public class ProxyService {

    private static final int DEFAULT_TIMEOUT_MS = 30000;

    // hop-by-hop headers (RFC 9110) plus headers the JDK client or servlet container manages itself
    private static final Set<String> SKIPPED_HEADERS = new HashSet<String>(Arrays.asList(
            "connection", "keep-alive", "proxy-authenticate", "proxy-authorization", "te", "trailer",
            "transfer-encoding", "upgrade", "host", "content-length", "expect"));

    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public StoredResponse forward(CompiledRoute compiledRoute, String method, String requestPath,
                                  String query, Map<String, List<String>> requestHeaders,
                                  byte[] body, String correlationId) {
        GatewayRoute route = compiledRoute.getGatewayRoute();

        URI target = targetUri(compiledRoute, requestPath, query);
        int timeoutMs = route.getResponseTimeoutMs() == null || route.getResponseTimeoutMs() <= 0
                ? DEFAULT_TIMEOUT_MS : route.getResponseTimeoutMs();

        Map<String, List<String>> outbound = copyHeaders(requestHeaders);
        applyRules(route, "REQUEST", outbound);
        outbound.put("X-Correlation-ID", Collections.singletonList(correlationId));

        HttpRequest.Builder builder = HttpRequest.newBuilder(target)
                .timeout(Duration.ofMillis(timeoutMs))
                .method(method, body.length == 0
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofByteArray(body));

        for(Map.Entry<String, List<String>> header : outbound.entrySet()) {
            for(String value : header.getValue()) {
                builder.header(header.getKey(), value);
            }
        }

        try {
            HttpResponse<byte[]> response = httpClient.send(builder.build(),
                    HttpResponse.BodyHandlers.ofByteArray());

            Map<String, List<String>> inbound = copyHeaders(response.headers().map());
            applyRules(route, "RESPONSE", inbound);

            return new StoredResponse(response.statusCode(), inbound, response.body());
        }
        catch(HttpTimeoutException exception) {
            throw new GatewayPolicyException(HttpStatus.GATEWAY_TIMEOUT,
                    "Target did not respond in time", "TARGET_TIMEOUT");
        }
        catch(InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new GatewayPolicyException(HttpStatus.BAD_GATEWAY,
                    "Request to target was interrupted", "TARGET_ERROR");
        }
        catch(IOException exception) {
            throw new GatewayPolicyException(HttpStatus.BAD_GATEWAY,
                    "Target could not be reached", "TARGET_ERROR");
        }
    }

    // <targetBaseUrl><targetPathPrefix><rest of the path after the route's source prefix>?query
    URI targetUri(CompiledRoute compiledRoute, String requestPath, String query) {
        GatewayRoute route = compiledRoute.getGatewayRoute();

        String prefix = compiledRoute.getSourcePathPrefix();
        String rest = requestPath.startsWith(prefix) ? requestPath.substring(prefix.length()) : "";

        String base = route.getTargetBaseUrl();
        while(base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String targetPrefix = route.getTargetPathPrefix() == null ? "" : route.getTargetPathPrefix();
        if("/".equals(targetPrefix)) {
            targetPrefix = "";
        }
        if(targetPrefix.endsWith("/") && rest.startsWith("/")) {
            targetPrefix = targetPrefix.substring(0, targetPrefix.length() - 1);
        }

        String url = base + targetPrefix + rest;
        if(query != null && !query.isEmpty()) {
            url = url + "?" + query;
        }
        return URI.create(url);
    }

    private Map<String, List<String>> copyHeaders(Map<String, List<String>> source) {
        Map<String, List<String>> copy = new TreeMap<String, List<String>>(String.CASE_INSENSITIVE_ORDER);
        for(Map.Entry<String, List<String>> header : source.entrySet()) {
            String name = header.getKey();
            if(name == null || name.startsWith(":") || SKIPPED_HEADERS.contains(name.toLowerCase(Locale.ENGLISH))) {
                continue;
            }
            copy.put(name, new ArrayList<String>(header.getValue()));
        }
        return copy;
    }

    private void applyRules(GatewayRoute route, String direction, Map<String, List<String>> headers) {
        if(route.getHeaderRules() == null) {
            return;
        }
        for(HeaderRule rule : route.getHeaderRules()) {
            if(!direction.equalsIgnoreCase(rule.getDirection())) {
                continue;
            }
            String name = rule.getHeaderName();
            if(name == null || SKIPPED_HEADERS.contains(name.toLowerCase(Locale.ENGLISH))) {
                continue;
            }
            if("REMOVE".equalsIgnoreCase(rule.getAction())) {
                headers.remove(name);
            }
            else if("ADD".equalsIgnoreCase(rule.getAction())) {
                headers.put(name, new ArrayList<String>(Collections.singletonList(rule.getHeaderValue())));
            }
        }
    }
}
