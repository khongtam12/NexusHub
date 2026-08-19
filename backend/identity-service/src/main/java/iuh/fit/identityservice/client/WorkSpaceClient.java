package iuh.fit.identityservice.client;

import iuh.fit.identityservice.dto.request.TenantDTO;
import iuh.fit.identityservice.dto.response.ApiResponse;
import iuh.fit.identityservice.dto.response.TenantResponse;
import iuh.fit.identityservice.dto.response.WorkspaceConfigDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "workspace-service", url = "${workspace.service.base-url:http://localhost:8082}")
public interface WorkSpaceClient {
    // workspace-service bọc response trong ApiResponse{status,message,data} — trước đây khai
    // TenantResponse trần khiến Feign giải mã sai shape, id/name/slug luôn null (xem AuthenticationService).
    @PostMapping("/api/v1/tenant")
    ApiResponse<TenantResponse> createTenant(@RequestBody TenantDTO dto);

    @GetMapping("/api/v1/tenant/{tenantId}/settings")
    WorkspaceConfigDto getSettings(@PathVariable("tenantId") String tenantId);
}
