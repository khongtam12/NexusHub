package iuh.fit.identityservice.client;

import iuh.fit.identityservice.dto.request.TenantDTO;
import iuh.fit.identityservice.dto.response.TenantResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "workspace-service", url = "${workspace.service.base-url:http://localhost:8082}")
public interface WorkSpaceClient {
    @PostMapping("/api/v1/tenant")
    TenantResponse createTenant(@RequestBody TenantDTO dto);
}
