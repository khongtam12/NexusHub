package iuh.fit.channelservice.client;

import iuh.fit.channelservice.dto.response.BrandSummary;
import iuh.fit.channelservice.dto.response.ApiResponse;
import iuh.fit.channelservice.dto.response.TenantStatusResponse;
import iuh.fit.channelservice.dto.response.WorkspaceEntitlementsResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;
import java.util.Map;

@FeignClient(name = "workspace-service", url = "${workspace.service.base-url:http://localhost:8082}")
public interface WorkspaceClient {

    @GetMapping("/api/v1/tenant/{tenantId}/settings")
    Map<String, Object> getWorkspaceSettings(@PathVariable("tenantId") String tenantId);

    @PostMapping("/api/v1/domains/register-verified")
    void registerVerifiedDomain(
            @RequestParam("tenantId") String tenantId,
            @RequestParam("domain") String domain
    );

    @GetMapping("/api/v1/domains/tenant-id")
    String getTenantIdByAppId(@RequestParam("appId") String appId);

    @GetMapping("/api/v1/domains/app-id")
    String getAppIdByTenantId(@RequestParam("tenantId") String tenantId);

    @GetMapping("/api/v1/tenant/{tenantId}/status")
    TenantStatusResponse getTenantStatus(@PathVariable("tenantId") String tenantId);

    @GetMapping("/api/v1/tenant/{tenantId}/subscription/entitlements")
    ApiResponse<WorkspaceEntitlementsResponse> getEntitlements(@PathVariable("tenantId") String tenantId);

    @GetMapping("/api/v1/brands")
    List<BrandSummary> listBrands(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam("includeArchived") boolean includeArchived
    );
}
