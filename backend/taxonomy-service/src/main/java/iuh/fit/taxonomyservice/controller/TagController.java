package iuh.fit.taxonomyservice.controller;

import iuh.fit.taxonomyservice.dto.request.AssignTagRequest;
import iuh.fit.taxonomyservice.dto.request.BatchTagAssignmentRequest;
import iuh.fit.taxonomyservice.dto.request.CreateTagRequest;
import iuh.fit.taxonomyservice.dto.response.TagResponse;
import iuh.fit.taxonomyservice.model.EntityType;
import iuh.fit.taxonomyservice.service.TagService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/tags")
public class TagController {
    private final TagService tagService;

    public TagController(TagService tagService) {
        this.tagService = tagService;
    }

    @PostMapping
    public ResponseEntity<TagResponse> createTag(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody CreateTagRequest request) {
        return ResponseEntity.ok(tagService.createTag(tenantId, request));
    }

    @GetMapping
    public ResponseEntity<List<TagResponse>> listTags(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam EntityType entityType) {
        return ResponseEntity.ok(tagService.listTags(tenantId, entityType));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteTag(@RequestHeader("X-Tenant-Id") String tenantId, @PathVariable String id) {
        boolean deleted = tagService.deleteTag(tenantId, id);
        return deleted ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @PostMapping("/{id}/assignments")
    public ResponseEntity<TagResponse> assignTag(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id, @RequestBody AssignTagRequest request) {
        TagResponse response = tagService.assignTag(tenantId, id, request);
        return response == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}/assignments/{entityId}")
    public ResponseEntity<Void> unassignTag(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id, @PathVariable String entityId, @RequestParam EntityType entityType) {
        boolean removed = tagService.unassignTag(tenantId, id, entityType, entityId);
        return removed ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @GetMapping("/{id}/entities")
    public ResponseEntity<List<String>> listEntityIdsForTag(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id, @RequestParam EntityType entityType) {
        return ResponseEntity.ok(tagService.listEntityIdsForTag(tenantId, id, entityType));
    }

    @GetMapping("/assignments")
    public ResponseEntity<List<TagResponse>> listTagsForEntity(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam EntityType entityType, @RequestParam String entityId) {
        return ResponseEntity.ok(tagService.listTagsForEntity(tenantId, entityType, entityId));
    }

    @PostMapping("/assignments/batch")
    public ResponseEntity<Map<String, List<TagResponse>>> getTagsForEntities(@RequestBody BatchTagAssignmentRequest request) {
        return ResponseEntity.ok(tagService.getTagsForEntities(request.getTenantId(), request.getEntityType(), request.getEntityIds()));
    }
}
