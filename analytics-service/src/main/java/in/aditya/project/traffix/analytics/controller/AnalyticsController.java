package in.aditya.project.traffix.analytics.controller;

import in.aditya.project.traffix.analytics.model.RouteStats;
import in.aditya.project.traffix.analytics.service.AnalyticsService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    public AnalyticsController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    // platform admins see every tenant, tenant admins only their own organization
    @GetMapping("/routes")
    public List<RouteStats> routes(Authentication authentication) {
        boolean platformAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_PLATFORM_ADMIN".equals(a.getAuthority()));
        if(platformAdmin) {
            return analyticsService.stats(null);
        }

        Object organizationId = ((Jwt) authentication.getPrincipal()).getClaim("organizationId");
        if(!(organizationId instanceof Number)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Token has no organization");
        }
        return analyticsService.stats(((Number) organizationId).longValue());
    }
}
