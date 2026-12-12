package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.response.ContentCountResponse;
import iuh.fit.knowledgeservice.dto.response.KnowledgeQuotaStatusResponse;
import iuh.fit.knowledgeservice.dto.response.StorageUsageResponse;
import iuh.fit.knowledgeservice.service.KnowledgeContentStatsService;
import iuh.fit.knowledgeservice.service.KnowledgeSourceService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/knowledge/stats")
public class KnowledgeStatsController {
    private final KnowledgeContentStatsService statsService;
    private final KnowledgeSourceService sourceService;

    public KnowledgeStatsController(KnowledgeContentStatsService statsService,
            KnowledgeSourceService sourceService) {
        this.statsService = statsService;
        this.sourceService = sourceService;
    }

    @GetMapping("/content-counts")
    public ResponseEntity<List<ContentCountResponse>> contentCounts(@RequestHeader("X-Tenant-Id") String tenantId) {
        return ResponseEntity.ok(statsService.contentCounts(tenantId));
    }

    @GetMapping("/storage-usage")
    public ResponseEntity<StorageUsageResponse> storageUsage(@RequestHeader("X-Tenant-Id") String tenantId) {
        sourceService.reconcilePdfSourceSizesSafely(tenantId);
        return ResponseEntity.ok(statsService.storageUsage(tenantId));
    }

    @GetMapping("/quota-status")
    public ResponseEntity<KnowledgeQuotaStatusResponse> quotaStatus(@RequestHeader("X-Tenant-Id") String tenantId) {
        return ResponseEntity.ok(statsService.quotaStatus(tenantId));
    }
}
