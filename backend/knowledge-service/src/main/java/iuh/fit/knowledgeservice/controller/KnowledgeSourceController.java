package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.request.CreateSourceRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateSourceRequest;
import iuh.fit.knowledgeservice.dto.response.DeleteSourceResponse;
import iuh.fit.knowledgeservice.dto.response.SourceResponse;
import iuh.fit.knowledgeservice.dto.response.SourceSyncRunResponse;
import iuh.fit.knowledgeservice.dto.response.SyncStartedResponse;
import iuh.fit.knowledgeservice.service.KnowledgeSourceService;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/knowledge/sources")
public class KnowledgeSourceController {
    private final KnowledgeSourceService sourceService;
    private final SourceSyncRunService runService;

    public KnowledgeSourceController(KnowledgeSourceService sourceService, SourceSyncRunService runService) {
        this.sourceService = sourceService;
        this.runService = runService;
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

    // Giai đoạn D6 (§4.5 v0.1) -- 202 + runId, crawl chạy nền. Source đang có
    // run dở -> 409 (ném từ startSync).
    @PostMapping("/{id}/sync")
    public ResponseEntity<SyncStartedResponse> syncSource(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @PathVariable String id) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(sourceService.startSync(tenantId, id, userId));
    }

    // Giai đoạn D7 -- lịch sử run, mới nhất trước.
    @GetMapping("/{id}/runs")
    public ResponseEntity<List<SourceSyncRunResponse>> listRuns(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id, @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(runService.listRuns(tenantId, id, limit));
    }

    // Giai đoạn D7 -- UI poll mỗi 2s khi status = RUNNING.
    @GetMapping("/{id}/runs/{runId}")
    public ResponseEntity<SourceSyncRunResponse> getRun(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id, @PathVariable String runId) {
        return ResponseEntity.ok(runService.getRun(tenantId, runId));
    }

    // Giai đoạn C2 (N7).
    @PatchMapping("/{id}")
    public ResponseEntity<SourceResponse> updateSource(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id, @RequestBody UpdateSourceRequest request) {
        return ResponseEntity.ok(sourceService.updateSource(tenantId, id, request));
    }

    // Giai đoạn C3 (N8) -- deleteContents mặc định false, giữ đúng hành vi
    // cũ (chỉ xoá source, content mồ côi) trừ khi client gọi tường minh.
    @DeleteMapping("/{id}")
    public ResponseEntity<DeleteSourceResponse> deleteSource(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id,
            @RequestParam(defaultValue = "false") boolean deleteContents) {
        return ResponseEntity.ok(sourceService.deleteSource(tenantId, id, deleteContents));
    }
}
