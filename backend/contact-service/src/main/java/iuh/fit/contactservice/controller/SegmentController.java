package iuh.fit.contactservice.controller;

import iuh.fit.contactservice.dto.request.CreateSegmentRequest;
import iuh.fit.contactservice.dto.request.PreviewSegmentRequest;
import iuh.fit.contactservice.dto.request.UpdateSegmentRequest;
import iuh.fit.contactservice.dto.response.SegmentCountResponse;
import iuh.fit.contactservice.dto.response.SegmentResponse;
import iuh.fit.contactservice.model.SegmentEntityType;
import iuh.fit.contactservice.service.SegmentService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/segments")
public class SegmentController {
    private final SegmentService segmentService;

    public SegmentController(SegmentService segmentService) {
        this.segmentService = segmentService;
    }

    @PostMapping
    public ResponseEntity<SegmentResponse> createSegment(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody CreateSegmentRequest request) {
        return ResponseEntity.ok(segmentService.createSegment(tenantId, request));
    }

    @GetMapping
    public ResponseEntity<List<SegmentResponse>> listSegments(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam SegmentEntityType entityType) {
        return ResponseEntity.ok(segmentService.listSegments(tenantId, entityType));
    }

    @GetMapping("/{id}")
    public ResponseEntity<SegmentResponse> getSegmentById(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        SegmentResponse segment = segmentService.getSegmentById(tenantId, id);
        return segment == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(segment);
    }

    @GetMapping("/attribute-references")
    public ResponseEntity<List<SegmentResponse>> findSegmentsReferencingAttribute(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam SegmentEntityType entityType, @RequestParam String attributeKey) {
        return ResponseEntity.ok(segmentService.findSegmentsReferencingAttribute(tenantId, entityType, attributeKey));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<SegmentResponse> updateSegment(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody UpdateSegmentRequest request) {
        SegmentResponse updated = segmentService.updateSegment(tenantId, id, request);
        return updated == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteSegment(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        boolean deleted = segmentService.deleteSegment(tenantId, id);
        return deleted ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @GetMapping("/{id}/results")
    public ResponseEntity<Page<Object>> getSegmentResults(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<Object> results = segmentService.evaluateSegment(tenantId, id, pageable);
        return results == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(results);
    }

    @GetMapping("/{id}/count")
    public ResponseEntity<SegmentCountResponse> getSegmentCount(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        Long count = segmentService.countSegment(tenantId, id);
        return count == null ? ResponseEntity.notFound().build()
                : ResponseEntity.ok(SegmentCountResponse.builder().count(count).build());
    }

    @PostMapping("/preview")
    public ResponseEntity<Page<Object>> previewSegment(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody PreviewSegmentRequest request,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(segmentService.previewRule(tenantId, request.getEntityType(), request.getRule(), pageable));
    }
}
