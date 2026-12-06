package in.aditya.project.traffix.gateway.service;

import in.aditya.project.traffix.gateway.dto.responseDto.GatewayRoute;
import in.aditya.project.traffix.gateway.exception.GatewayPolicyException;
import in.aditya.project.traffix.gateway.model.StoredResponse;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Optional;

// Stores the first response of a POST that carries an Idempotency-Key header in Redis.
// A repeated request with the same key gets the stored response instead of reaching the target.

@Service
public class IdempotencyService {

    public static final String HEADER = "Idempotency-Key";

    private static final String PENDING = "PENDING";
    private static final Duration PENDING_TTL = Duration.ofSeconds(60);
    private static final Duration RESPONSE_TTL = Duration.ofHours(24);
    private static final int MAX_KEY_LENGTH = 200;

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public IdempotencyService(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public enum State { PROCEED, IN_PROGRESS, REPLAY }

    public static class Decision {
        private final State state;
        private final StoredResponse response;

        private Decision(State state, StoredResponse response) {
            this.state = state;
            this.response = response;
        }

        public State getState() { return state; }

        public Optional<StoredResponse> getResponse() { return Optional.ofNullable(response); }
    }

    // Either claims the key (PROCEED), reports that another request owns it (IN_PROGRESS),
    // or returns the stored response (REPLAY).
    public Decision begin(GatewayRoute route, String idempotencyKey) {
        if(idempotencyKey.length() > MAX_KEY_LENGTH) {
            throw new GatewayPolicyException(HttpStatus.BAD_REQUEST,
                    "Idempotency-Key is too long", "BAD_IDEMPOTENCY_KEY");
        }
        String key = redisKey(route, idempotencyKey);
        try {
            Boolean claimed = redisTemplate.opsForValue().setIfAbsent(key, PENDING, PENDING_TTL);
            if(Boolean.TRUE.equals(claimed)) {
                return new Decision(State.PROCEED, null);
            }

            String existing = redisTemplate.opsForValue().get(key);
            if(existing == null) {
                // expired between the two calls, retry the claim once
                claimed = redisTemplate.opsForValue().setIfAbsent(key, PENDING, PENDING_TTL);
                return Boolean.TRUE.equals(claimed)
                        ? new Decision(State.PROCEED, null)
                        : new Decision(State.IN_PROGRESS, null);
            }
            if(PENDING.equals(existing)) {
                return new Decision(State.IN_PROGRESS, null);
            }
            return new Decision(State.REPLAY, objectMapper.readValue(existing, StoredResponse.class));
        }
        catch(GatewayPolicyException exception) {
            throw exception;
        }
        catch(Exception exception) {
            throw unavailable();
        }
    }

    // Keep responses that are final; drop the claim on server errors so the client can retry.
    public void complete(GatewayRoute route, String idempotencyKey, StoredResponse response) {
        String key = redisKey(route, idempotencyKey);
        try {
            if(response.getStatus() >= 500) {
                redisTemplate.delete(key);
                return;
            }
            redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(response), RESPONSE_TTL);
        }
        catch(Exception exception) {
            abandon(route, idempotencyKey);
        }
    }

    public void abandon(GatewayRoute route, String idempotencyKey) {
        try {
            redisTemplate.delete(redisKey(route, idempotencyKey));
        }
        catch(Exception ignored) {
            // the pending claim expires on its own
        }
    }

    private String redisKey(GatewayRoute route, String idempotencyKey) {
        return "gateway:idem:" + route.getOrganizationId() + ":" + route.getRouteId() + ":" + idempotencyKey;
    }

    private GatewayPolicyException unavailable() {
        return new GatewayPolicyException(HttpStatus.SERVICE_UNAVAILABLE,
                "Idempotency store is temporarily unavailable", "POLICY_UNAVAILABLE");
    }
}
