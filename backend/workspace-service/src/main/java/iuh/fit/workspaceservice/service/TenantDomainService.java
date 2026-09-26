package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.dto.WorkspaceConfigDto;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantDomain;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.repository.TenantDomainRepository;
import iuh.fit.workspaceservice.repository.TenantRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class TenantDomainService {
    private final TenantDomainRepository tenantDomainRepository;
    private final TenantRepository tenantRepository;
    private final TenantService tenantService;

    @Transactional
    public void registerVerifiedDomain(String tenantId, String rawDomain) {
        if (rawDomain == null || rawDomain.isBlank())
            return;

        // Clean domain URL (remove protocol, www, paths)
        String cleanDomain = rawDomain.replace("http://", "")
                .replace("https://", "")
                .replace("www.", "")
                .split("/")[0]
                .toLowerCase()
                .trim();

        if (tenantDomainRepository.existsByDomain(cleanDomain)) {
            log.info("Domain {} already registered in tenant_domain.", cleanDomain);
            return;
        }

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Workspace not found with ID: " + tenantId));

        TenantDomain tenantDomain = TenantDomain.builder()
                .tenant(tenant)
                .domain(cleanDomain)
                .isCustom(true)
                .isVerified(true)
                .build();

        tenantDomainRepository.save(tenantDomain);
        log.info("Registered and verified domain {} for tenantId={}", cleanDomain, tenantId);
    }
    @Transactional(readOnly = true)
    public boolean isDomainVerifiedForApp(String appId, String rawOrigin) {
        if (appId == null || appId.isBlank() || rawOrigin == null || rawOrigin.isBlank()) {
            return false;
        }
        String cleanDomain = rawOrigin.replace("http://", "")
                .replace("https://", "")
                .replace("www.", "")
                .split("/")[0]
                .split(":")[0]
                .toLowerCase()
                .trim();

        return tenantRepository.findByAppId(appId)
                // Tenant bị khoá coi như appId không tồn tại — không lộ ra ngoài rằng tenant
                // này có tồn tại nhưng đang bị khoá (widget công khai, Phase 4).
                .filter(tenant -> tenant.getStatus() == TenantStatus.ACTIVE)
                .map(tenant -> {
                    return tenantDomainRepository.findByDomain(cleanDomain)
                            .map(td -> td.getTenant().getId().equals(tenant.getId())
                                    && Boolean.TRUE.equals(td.getIsVerified()))
                            .orElse(false);
                })
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public java.util.Optional<String> getTenantIdByAppId(String appId) {
        if (appId == null || appId.isBlank())
            return java.util.Optional.empty();
        return tenantRepository.findByAppId(appId)
                // Cùng lý do ở trên: tenant bị khoá coi như appId không tồn tại.
                .filter(tenant -> tenant.getStatus() == TenantStatus.ACTIVE)
                .map(Tenant::getId);
    }

    @Transactional(readOnly = true)
    public java.util.Optional<String> getAppIdByTenantId(String tenantId) {
        if (tenantId == null || tenantId.isBlank())
            return java.util.Optional.empty();

        try {
            WorkspaceConfigDto settings = tenantService.getWorkspaceSettings(tenantId);
            if (settings != null && settings.getAppId() != null && !settings.getAppId().isBlank()) {
                return java.util.Optional.of(settings.getAppId());
            }
        } catch (Exception e) {
            log.warn("Could not fetch workspace settings from TenantService: {}", e.getMessage());
        }

        return tenantRepository.findById(tenantId).map(Tenant::getAppId);
    }
}
