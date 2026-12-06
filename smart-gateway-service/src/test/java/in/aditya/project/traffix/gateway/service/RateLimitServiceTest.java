package in.aditya.project.traffix.gateway.service;

import in.aditya.project.traffix.gateway.dto.responseDto.GatewayRoute;
import in.aditya.project.traffix.gateway.exception.GatewayPolicyException;
import in.aditya.project.traffix.gateway.model.RateLimitResult;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

class RateLimitServiceTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final RateLimitService service = new RateLimitService(redis);

    @SuppressWarnings("unchecked")
    private void redisReturns(String value) {
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(value);
    }

    private GatewayRoute limited(Integer perMinute) {
        GatewayRoute route = RouteRegistryTest.route("r", "/acme/**");
        route.setRequestsPerMinute(perMinute);
        return route;
    }

    @Test
    void skipsWhenNoLimitConfigured() {
        RateLimitResult result = service.check(limited(null), "1.2.3.4");
        assertTrue(result.isAllowed());
        verifyNoInteractions(redis);
    }

    @Test
    void allowsUnderLimitAndBlocksOver() {
        redisReturns("3:40");
        RateLimitResult ok = service.check(limited(5), "1.2.3.4");
        assertTrue(ok.isAllowed());
        assertEquals(2, ok.getRemaining());

        redisReturns("6:40");
        RateLimitResult blocked = service.check(limited(5), "1.2.3.4");
        assertFalse(blocked.isAllowed());
        assertEquals(40, blocked.getRetryAfterSeconds());
    }

    @Test
    void failsClosedWhenRedisIsDown() {
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenThrow(new RuntimeException("down"));
        GatewayPolicyException e = assertThrows(GatewayPolicyException.class,
                () -> service.check(limited(5), "1.2.3.4"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, e.getStatus());
    }
}
