package iuh.fit.knowledgeservice.client;

import iuh.fit.knowledgeservice.service.plan.WorkspaceEntitlementsEnvelope;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "workspace-entitlements-client",
        url = "${workspace.service.base-url:http://localhost:8082}")
public interface WorkspaceEntitlementsClient {
    @GetMapping("/api/v1/tenant/{tenantId}/subscription/entitlements")
    WorkspaceEntitlementsEnvelope getEntitlements(@PathVariable("tenantId") String tenantId);
}
