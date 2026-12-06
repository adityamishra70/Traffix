package in.aditya.project.traffix.gateway.service;

import in.aditya.project.traffix.gateway.dto.responseDto.GatewayErrorResponse;
import in.aditya.project.traffix.gateway.dto.responseDto.GatewayRoute;
import in.aditya.project.traffix.gateway.model.CompiledRoute;
import in.aditya.project.traffix.gateway.model.RateLimitResult;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import in.aditya.project.traffix.gateway.exception.GatewayPolicyException;
import in.aditya.project.traffix.gateway.event.RequestEventPublisher;
import in.aditya.project.traffix.gateway.model.StoredResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class GatewayService {

    private static final String IDEMPOTENT_REPLAY_HEADER = "Idempotent-Replayed";

    // route registry to get the specific route -> gives the compiled route

    private final RouteRegistry routeRegistry;
    private final ObjectMapper objectMapper;
    private final RateLimitService rateLimitService;
    private final IdempotencyService idempotencyService;
    private final ProxyService proxyService;
    private final RequestEventPublisher eventPublisher;
    private final ClientIpResolver clientIpResolver;

    public GatewayService(RouteRegistry routeRegistry, ObjectMapper objectMapper,
                          RateLimitService rateLimitService, IdempotencyService idempotencyService,
                          ProxyService proxyService, RequestEventPublisher eventPublisher,
                          ClientIpResolver clientIpResolver) {
        this.routeRegistry = routeRegistry;
        this.objectMapper = objectMapper;
        this.rateLimitService = rateLimitService;
        this.idempotencyService = idempotencyService;
        this.proxyService = proxyService;
        this.eventPublisher = eventPublisher;
        this.clientIpResolver = clientIpResolver;
    }

    public ResponseEntity<byte[]> handle(HttpServletRequest request) {
        long startedAt = System.nanoTime();
        String correlationId = correlationId(request);

        GatewayRoute route = null;
        String outcome = "TARGET_ERROR";
        int statusCode = HttpStatus.INTERNAL_SERVER_ERROR.value();
        boolean rateLimited = false;
        ResponseEntity<byte[]> result;

        try {
            Optional<CompiledRoute> matchedRoute = routeRegistry.find(request.getRequestURI());

            if(!matchedRoute.isPresent()) {
                outcome = "ROUTE_NOT_FOUND";
                result = error(HttpStatus.NOT_FOUND, "No active route matches this request",
                        correlationId, null);
            }
            else {
                CompiledRoute compiledRoute = matchedRoute.get();
                route = compiledRoute.getGatewayRoute();

                if(!route.getAllowedMethods().contains(request.getMethod())) {
                    outcome = "METHOD_NOT_ALLOWED";
                    HttpHeaders headers = new HttpHeaders();
                    headers.set(HttpHeaders.ALLOW, String.join(", ", route.getAllowedMethods()));
                    result = error(HttpStatus.METHOD_NOT_ALLOWED,
                            "HTTP method is not allowed for this route", correlationId, headers);
                }
                else {
                    RateLimitResult rateLimit = rateLimitService.check(route, clientIp(request));
                    HttpHeaders policyHeaders = rateLimitHeaders(rateLimit);

                    if(!rateLimit.isAllowed()) {
                        rateLimited = true;
                        outcome = "RATE_LIMITED";
                        policyHeaders.set(HttpHeaders.RETRY_AFTER,
                                String.valueOf(rateLimit.getRetryAfterSeconds()));
                        result = error(HttpStatus.TOO_MANY_REQUESTS, "Rate limit exceeded",
                                correlationId, policyHeaders);
                    }
                    else {
                        result = forward(compiledRoute, request, correlationId, policyHeaders);
                        outcome = result.getHeaders().getFirst(IDEMPOTENT_REPLAY_HEADER) != null
                                ? "IDEMPOTENT_REPLAY" : "PROXIED";
                    }
                }
            }
        }
        catch(GatewayPolicyException exception) {
            outcome = exception.getOutcome();
            result = error(exception.getStatus(), exception.getMessage(), correlationId, null);
        }
        catch(RuntimeException exception) {
            outcome = "GATEWAY_ERROR";
            result = error(HttpStatus.INTERNAL_SERVER_ERROR, "Gateway failed to process the request",
                    correlationId, null);
        }

        statusCode = result.getStatusCode().value();
        long durationMs = (System.nanoTime() - startedAt) / 1_000_000;
        eventPublisher.publish(route, request.getMethod(), request.getRequestURI(), outcome,
                statusCode, rateLimited, durationMs, correlationId);

        return result;
    }

    private ResponseEntity<byte[]> forward(CompiledRoute compiledRoute, HttpServletRequest request,
                                           String correlationId, HttpHeaders policyHeaders) {
        GatewayRoute route = compiledRoute.getGatewayRoute();
        byte[] body = readBody(request);

        String idempotencyKey = request.getHeader(IdempotencyService.HEADER);
        boolean idempotent = route.isIdempotencyEnabled() && "POST".equals(request.getMethod())
                && idempotencyKey != null && !idempotencyKey.trim().isEmpty();

        if(idempotent) {
            idempotencyKey = idempotencyKey.trim();
            IdempotencyService.Decision decision = idempotencyService.begin(route, idempotencyKey);

            if(decision.getState() == IdempotencyService.State.IN_PROGRESS) {
                throw new GatewayPolicyException(HttpStatus.CONFLICT,
                        "A request with this Idempotency-Key is already in progress", "IDEMPOTENCY_CONFLICT");
            }
            if(decision.getState() == IdempotencyService.State.REPLAY) {
                policyHeaders.set(IDEMPOTENT_REPLAY_HEADER, "true");
                return toResponse(decision.getResponse().get(), correlationId, policyHeaders);
            }
        }

        StoredResponse response;
        try {
            response = proxyService.forward(compiledRoute, request.getMethod(), request.getRequestURI(),
                    request.getQueryString(), requestHeaders(request), body, correlationId);
        }
        catch(RuntimeException exception) {
            if(idempotent) {
                idempotencyService.abandon(route, idempotencyKey);
            }
            throw exception;
        }

        if(idempotent) {
            idempotencyService.complete(route, idempotencyKey, response);
        }
        return toResponse(response, correlationId, policyHeaders);
    }

    private ResponseEntity<byte[]> toResponse(StoredResponse stored, String correlationId,
                                              HttpHeaders policyHeaders) {
        HttpHeaders headers = new HttpHeaders();
        for(Map.Entry<String, List<String>> header : stored.getHeaders().entrySet()) {
            headers.put(header.getKey(), new ArrayList<String>(header.getValue()));
        }
        for(String name : policyHeaders.headerNames()) {
            headers.put(name, new ArrayList<String>(policyHeaders.getOrEmpty(name)));
        }
        headers.set("X-Correlation-ID", correlationId);

        return ResponseEntity.status(stored.getStatus()).headers(headers).body(stored.getBody());
    }

    private Map<String, List<String>> requestHeaders(HttpServletRequest request) {
        Map<String, List<String>> headers = new LinkedHashMap<String, List<String>>();
        Enumeration<String> names = request.getHeaderNames();
        while(names != null && names.hasMoreElements()) {
            String name = names.nextElement();
            headers.put(name, Collections.list(request.getHeaders(name)));
        }
        return headers;
    }

    private byte[] readBody(HttpServletRequest request) {
        try {
            return request.getInputStream().readAllBytes();
        }
        catch(IOException exception) {
            throw new GatewayPolicyException(HttpStatus.BAD_REQUEST,
                    "Request body could not be read", "BAD_REQUEST");
        }
    }

    private String clientIp(HttpServletRequest request) {
        return clientIpResolver.resolve(request);
    }


    // helper methods


    // if correlation id exists then ok else new id

    private String correlationId(HttpServletRequest request) {
        String correlationId = request.getHeader("X-Correlation-ID");

        if(correlationId == null || correlationId.trim().isEmpty()) {
            return UUID.randomUUID().toString();
        }
        return correlationId;
    }

    private HttpHeaders rateLimitHeaders(RateLimitResult result) {
        HttpHeaders headers = new HttpHeaders();
        if(result.getLimit() > 0) {
            headers.set("X-RateLimit-Limit", String.valueOf(result.getLimit()));
            headers.set("X-RateLimit-Remaining", String.valueOf(result.getRemaining()));
        }
        return headers;
    }


    // if error occurred this is used
    private ResponseEntity<byte[]> error(HttpStatus status,
                                         String message,
                                         String correlationId,
                                         HttpHeaders additionalHeaders) {

        GatewayErrorResponse response = new GatewayErrorResponse(status.value(), message,
                correlationId, LocalDateTime.now());

        HttpHeaders headers = additionalHeaders == null ? new HttpHeaders() : additionalHeaders;

        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Correlation-ID", correlationId);

        return ResponseEntity.status(status).headers(headers)
                .body(objectMapper.writeValueAsString(response).getBytes(StandardCharsets.UTF_8));
    }
}