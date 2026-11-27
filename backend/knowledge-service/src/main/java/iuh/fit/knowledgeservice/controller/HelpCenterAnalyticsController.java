package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.response.HelpCenterAnalyticsResponse;
import iuh.fit.knowledgeservice.dto.response.HelpCenterArticleFeedbackResponse;
import iuh.fit.knowledgeservice.service.HelpCenterEngagementService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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

    @GetMapping("/help-center/{contentId}/feedback")
    public ResponseEntity<HelpCenterArticleFeedbackResponse> articleFeedback(
            @RequestHeader("X-Tenant-Id") String tenantId, @PathVariable String contentId,
            @RequestParam(name = "days", required = false) Integer days) {
        return ResponseEntity.ok(engagementService.articleFeedback(tenantId, contentId, days));
    }
}
