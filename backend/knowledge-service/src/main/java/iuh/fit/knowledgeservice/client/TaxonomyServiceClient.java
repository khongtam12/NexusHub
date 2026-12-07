package iuh.fit.knowledgeservice.client;

import iuh.fit.knowledgeservice.dto.request.AssignTagRequest;
import iuh.fit.knowledgeservice.dto.response.TagResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// Epic 1.5 (knowledge-feature-plan-v0.1.md) -- gắn tag qua API có sẵn của
// taxonomy-service, không lưu bản sao liên kết tag ở knowledge-service
// (knowledge-schema-v0.1.md §2.5). Cùng pattern Feign đã dùng ở
// contact-service (client/TaxonomyServiceClient.java bên đó).
@FeignClient(name = "taxonomy", url = "${taxonomy.service.base-url}")
public interface TaxonomyServiceClient {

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
