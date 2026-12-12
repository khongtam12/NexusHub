package iuh.fit.workspaceservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

@FeignClient(name = "knowledgeUsageClient", url = "${knowledge.service.base-url:http://localhost:8092}")
public interface KnowledgeUsageClient {

    @GetMapping("/api/v1/knowledge/internal/tenants/{tenantId}/storage-usage")
    Map<String, Long> getStorageUsage(@PathVariable("tenantId") String tenantId);
}
