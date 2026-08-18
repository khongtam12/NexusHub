package iuh.fit.channelservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import org.springframework.web.bind.annotation.GetMapping;

@FeignClient(name = "workspace-service", url = "${workspace.service.base-url:http://localhost:8082}")
public interface WorkspaceClient {

    @PostMapping("/api/v1/domains/register-verified")
    void registerVerifiedDomain(
            @RequestParam("tenantId") String tenantId,
            @RequestParam("domain") String domain
    );

    @GetMapping("/api/v1/domains/tenant-id")
    String getTenantIdByAppId(@RequestParam("appId") String appId);

    @GetMapping("/api/v1/domains/app-id")
    String getAppIdByTenantId(@RequestParam("tenantId") String tenantId);
}
