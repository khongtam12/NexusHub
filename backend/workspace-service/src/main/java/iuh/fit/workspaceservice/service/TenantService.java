package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.workspaceservice.dto.request.TenantDTO;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantMemberResponse;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.util.IdGeneratorService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class TenantService {
    private final TenantRepository tenantRepository;
    private final IdGeneratorService idGenerator;
    private final MembershipClient membershipClient;

    public TenantService(TenantRepository tenantRepository, IdGeneratorService idGenerator, MembershipClient membershipClient) {
        this.tenantRepository = tenantRepository;
        this.idGenerator = idGenerator;
        this.membershipClient = membershipClient;
    }

    @Transactional
    public Tenant save(TenantDTO tenant) {
        if (tenant.getName() == null || tenant.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "tenant name is required");
        }
        if (tenant.getCreatorUserId() == null || tenant.getCreatorUserId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "creatorUserId is required");
        }

        // Check for duplicate workspace/tenant name created by this user
        java.util.List<Tenant> existingUserTenants = getTenantsByUserId(tenant.getCreatorUserId());
        String newTenantNameTrimmed = tenant.getName().trim();
        for (Tenant existing : existingUserTenants) {
            if (existing.getName().trim().equalsIgnoreCase(newTenantNameTrimmed)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bạn đã tạo một workspace với tên này rồi");
            }
        }

        Tenant tenantEntity = new Tenant();
        tenantEntity.setId(idGenerator.generateNextTenantId());
        tenantEntity.setName(tenant.getName());
        tenantEntity.setSlug(slugify(tenant.getName()) + "-" + tenantEntity.getId().toLowerCase(Locale.ROOT));
        tenantEntity.setStatus(TenantStatus.ACTIVE);
        tenantEntity.setActiveMode(TenantMode.RAG_MODE);
        tenantEntity.setMaxAgents(tenant.getMaxAgents());
        tenantEntity.setMaxChannels(10);
        tenantEntity.setMaxKbSizeMb(1024);

        Tenant savedTenant = tenantRepository.save(tenantEntity);

        try {
            membershipClient.createTenantMember(new CreateTenantMemberRequest(
                    savedTenant.getId(),
                    tenant.getCreatorUserId(),
                    LocalDateTime.now()
            ));
        } catch (Exception ex) {
            tenantRepository.deleteById(savedTenant.getId());
            throw new IllegalStateException("Failed to create owner member for tenant", ex);
        }

        return savedTenant;
    }

    public List<Tenant> getTenantsByUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            return Collections.emptyList();
        }

        try {
            List<TenantMemberResponse> memberships =
                    membershipClient.getMembershipsByUserId(userId);
            if (memberships == null || memberships.isEmpty()) {
                return Collections.emptyList();
            }

           List<String> tenantIds = memberships.stream()
                    .map(m -> m.getTenantId())
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());

            if (tenantIds.isEmpty()) {
                return Collections.emptyList();
            }

            return tenantRepository.findByIdIn(tenantIds);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to retrieve tenants for user ID: " + userId, ex);
        }
    }

    private String slugify(String value) {
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return normalized
                .toLowerCase(Locale.ROOT)
                .trim()
                .replaceAll("[^a-z0-9\\s-]", "")
                .replaceAll("\\s+", "-")
                .replaceAll("-+", "-");
    }
}
