package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.response.HelpCenterAnalyticsResponse;
import iuh.fit.knowledgeservice.service.HelpCenterEngagementService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Không đặt dưới /api/v1/knowledge/helpcenter/: tiền tố đó được PlanEntitlementWebConfig
// coi là Help Center công khai. Gateway yêu cầu knowledge:view_analytics.
@RestController
@RequestMapping("/api/v1/knowledge/analytics")
public class HelpCenterAnalyticsController {
    private final HelpCenterEngagementService engagementService;

    public HelpCenterAnalyticsController(HelpCenterEngagementService engagementService) {
        this.engagementService = engagementService;
    }

    @GetMapping("/help-center")
    public ResponseEntity<HelpCenterAnalyticsResponse> helpCenter(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(name = "days", required = false) Integer days) {
        return ResponseEntity.ok(engagementService.analytics(tenantId, days));
    }
}
