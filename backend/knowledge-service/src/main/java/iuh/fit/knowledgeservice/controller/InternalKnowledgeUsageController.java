package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.response.KnowledgeQuotaStatusResponse;
import iuh.fit.knowledgeservice.dto.response.StorageUsageResponse;
import iuh.fit.knowledgeservice.service.KnowledgeContentStatsService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/knowledge/internal/tenants")
public class InternalKnowledgeUsageController {
    private final KnowledgeContentStatsService statsService;

    public InternalKnowledgeUsageController(KnowledgeContentStatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping("/{tenantId}/storage-usage")
    public ResponseEntity<StorageUsageResponse> storageUsage(@PathVariable String tenantId) {
        return ResponseEntity.ok(statsService.storageUsage(tenantId));
    }

    @GetMapping("/{tenantId}/quota-status")
    public ResponseEntity<KnowledgeQuotaStatusResponse> quotaStatus(@PathVariable String tenantId) {
        return ResponseEntity.ok(statsService.quotaStatus(tenantId));
    }
}
