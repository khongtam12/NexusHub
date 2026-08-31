package iuh.fit.contactservice.client;

import iuh.fit.contactservice.dto.request.AssignTagRequest;
import iuh.fit.contactservice.dto.request.BatchTagAssignmentRequest;
import iuh.fit.contactservice.dto.response.AttributeDefinitionResponse;
import iuh.fit.contactservice.dto.response.TagResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

/**
 * Client goi sang taxonomy-service. Giai doan 1 (F2/F4) bat dau dung that
 * trong logic nghiep vu cua ContactService.
 */
@FeignClient(name = "taxonomy", url = "${taxonomy.service.base-url}")
public interface TaxonomyServiceClient {

    @GetMapping("/api/v1/attribute-definitions")
    List<AttributeDefinitionResponse> listAttributeDefinitions(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam("entityType") String entityType,
            @RequestParam("includeArchived") boolean includeArchived);

    @PostMapping("/api/v1/tags/assignments/batch")
    Map<String, List<TagResponse>> getTagsForEntities(@RequestBody BatchTagAssignmentRequest request);

    @PostMapping("/api/v1/tags/{tagId}/assignments")
    TagResponse assignTag(@PathVariable("tagId") String tagId,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody AssignTagRequest request);

    @DeleteMapping("/api/v1/tags/{tagId}/assignments/{entityId}")
    void unassignTag(@PathVariable("tagId") String tagId, @PathVariable("entityId") String entityId,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestParam("entityType") String entityType);

    @GetMapping("/api/v1/tags/assignments")
    List<TagResponse> listTagsForEntity(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam("entityType") String entityType, @RequestParam("entityId") String entityId);

    @GetMapping("/api/v1/tags/{tagId}/entities")
    List<String> listEntityIdsForTag(@PathVariable("tagId") String tagId,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestParam("entityType") String entityType);
}
