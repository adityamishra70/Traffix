package in.aditya.project.traffix.analytics.controller;

import in.aditya.project.traffix.analytics.model.AnalyticsSummary;
import in.aditya.project.traffix.analytics.service.AnalysisService;
import in.aditya.project.traffix.analytics.service.AnalyticsService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;
    private final AnalysisService analysisService;

    public AnalyticsController(AnalyticsService analyticsService, AnalysisService analysisService) {
        this.analyticsService = analyticsService;
        this.analysisService = analysisService;
    }

    // Platform admins may pass organizationId (omit for all tenants); tenant admins are always
    // limited to the organization in their token, whatever they pass.
    @GetMapping("/summary")
    public AnalyticsSummary summary(Authentication authentication,
                                    @RequestParam(defaultValue = "24") int hours,
                                    @RequestParam(required = false) Long organizationId) {
        return analyticsService.summary(scope(authentication, organizationId), hours);
    }

    @PostMapping("/analyze")
    public Map<String, Object> analyze(Authentication authentication,
                                       @RequestParam(defaultValue = "24") int hours,
                                       @RequestParam(required = false) Long organizationId) {
        return analysisService.analyze(scope(authentication, organizationId), hours);
    }

    private Long scope(Authentication authentication, Long requestedOrganizationId) {
        boolean platformAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_PLATFORM_ADMIN".equals(a.getAuthority()));
        if(platformAdmin) {
            return requestedOrganizationId;
        }
        Object organizationId = ((Jwt) authentication.getPrincipal()).getClaim("organizationId");
        if(!(organizationId instanceof Number)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Token has no organization");
        }
        return ((Number) organizationId).longValue();
    }
}
