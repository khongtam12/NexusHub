package iuh.fit.conversationservice.client;

import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.WorkspaceEntitlementsResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

@FeignClient(name = "workspace-entitlements-client",
        url = "${workspace.service.base-url:http://localhost:8082}")
public interface WorkspaceEntitlementsClient {
    @GetMapping("/api/v1/tenant/{tenantId}/subscription/entitlements")
    ApiResponse<WorkspaceEntitlementsResponse> getEntitlements(@PathVariable("tenantId") String tenantId);

    @GetMapping("/api/v1/tenant/{tenantId}/settings")
    Map<String, Object> getWorkspaceSettings(@PathVariable("tenantId") String tenantId);
}
