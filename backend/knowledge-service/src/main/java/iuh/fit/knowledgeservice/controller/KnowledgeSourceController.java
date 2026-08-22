package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.request.CreateSourceRequest;
import iuh.fit.knowledgeservice.dto.response.SourceResponse;
import iuh.fit.knowledgeservice.dto.response.SyncResultResponse;
import iuh.fit.knowledgeservice.service.KnowledgeSourceService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/knowledge/sources")
public class KnowledgeSourceController {
    private final KnowledgeSourceService sourceService;

    public KnowledgeSourceController(KnowledgeSourceService sourceService) {
        this.sourceService = sourceService;
    }

    @PostMapping
    public ResponseEntity<SourceResponse> createSource(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody CreateSourceRequest request) {
        return ResponseEntity.ok(sourceService.createSource(tenantId, request));
    }

    @GetMapping
    public ResponseEntity<List<SourceResponse>> listSources(@RequestHeader("X-Tenant-Id") String tenantId) {
        return ResponseEntity.ok(sourceService.listSources(tenantId));
    }

    @PostMapping("/{id}/sync")
    public ResponseEntity<SyncResultResponse> syncSource(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @PathVariable String id) {
        return ResponseEntity.ok(sourceService.syncSource(tenantId, id, userId));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteSource(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        sourceService.deleteSource(tenantId, id);
        return ResponseEntity.noContent().build();
    }
}
