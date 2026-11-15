package iuh.fit.membershipservice.client;

import iuh.fit.membershipservice.dto.response.WorkspaceNameResponse;
import iuh.fit.membershipservice.dto.response.ApiResponse;
import iuh.fit.membershipservice.dto.response.WorkspaceEntitlementsResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "workspaceClient", url = "${workspace.service.base-url}")
public interface WorkspaceClient {

    @GetMapping("/api/v1/tenant/{tenantId}/settings")
    WorkspaceNameResponse getWorkspace(@PathVariable("tenantId") String tenantId);

    @GetMapping("/api/v1/tenant/{tenantId}/subscription/entitlements")
    ApiResponse<WorkspaceEntitlementsResponse> getEntitlements(@PathVariable("tenantId") String tenantId);
}
