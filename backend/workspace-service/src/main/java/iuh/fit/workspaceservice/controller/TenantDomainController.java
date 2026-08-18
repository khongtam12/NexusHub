package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.service.TenantDomainService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/domains")
@RequiredArgsConstructor
public class TenantDomainController {
    private final TenantDomainService tenantDomainService;

    @PostMapping("/register-verified")
    public ResponseEntity<Void> registerVerifiedDomain(
            @RequestParam("tenantId") String tenantId,
            @RequestParam("domain") String domain
    ) {
        tenantDomainService.registerVerifiedDomain(tenantId, domain);
        return ResponseEntity.ok().build();
    }
    @GetMapping("/verify-origin")
    public ResponseEntity<Boolean> verifyDomainOrigin(
            @RequestParam("appId") String appId,
            @RequestParam("origin") String origin
    ) {
        boolean isValid = tenantDomainService.isDomainVerifiedForApp(appId, origin);
        return ResponseEntity.ok(isValid);
    }

    @GetMapping("/tenant-id")
    public ResponseEntity<String> getTenantIdByAppId(@RequestParam("appId") String appId) {
        return tenantDomainService.getTenantIdByAppId(appId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/app-id")
    public ResponseEntity<String> getAppIdByTenantId(@RequestParam("tenantId") String tenantId) {
        return tenantDomainService.getAppIdByTenantId(tenantId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
