package in.aditya.project.traffix.gateway.service;

import in.aditya.project.traffix.gateway.dto.responseDto.GatewayRoute;
import in.aditya.project.traffix.gateway.model.CompiledRoute;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class RouteRegistryTest {

    static GatewayRoute route(String routeId, String pattern) {
        GatewayRoute route = new GatewayRoute();
        route.setOrganizationId(1L);
        route.setRouteId(routeId);
        route.setPathPattern(pattern);
        route.setTargetBaseUrl("http://localhost:9000");
        route.setTargetPathPrefix("/");
        route.setActive(true);
        return route;
    }

    @Test
    void picksMostSpecificRoute() {
        RouteRegistry registry = new RouteRegistry();
        registry.replaceAll(Arrays.asList(route("wide", "/acme/**"), route("narrow", "/acme/orders/**")));

        Optional<CompiledRoute> found = registry.find("/acme/orders/42");

        assertTrue(found.isPresent());
        assertEquals("narrow", found.get().getGatewayRoute().getRouteId());
        assertEquals("wide", registry.find("/acme/users/1").get().getGatewayRoute().getRouteId());
    }

    @Test
    void noMatchAndReplaceAll() {
        RouteRegistry registry = new RouteRegistry();
        assertFalse(registry.find("/acme/x").isPresent());

        registry.replaceAll(Arrays.asList(route("a", "/acme/**")));
        assertTrue(registry.find("/acme/x").isPresent());

        registry.replaceAll(null);
        assertFalse(registry.find("/acme/x").isPresent());
    }
}
