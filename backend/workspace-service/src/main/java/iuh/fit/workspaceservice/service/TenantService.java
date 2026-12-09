package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.WorkspaceConfigDto;
import iuh.fit.workspaceservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.workspaceservice.dto.request.TenantDTO;
import iuh.fit.workspaceservice.dto.request.UpdateWorkspaceSettingsRequest;
import iuh.fit.workspaceservice.mapper.TenantMapper;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.dto.response.TenantMemberResponse;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.repository.TenantRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import iuh.fit.workspaceservice.service.billing.SubscriptionService;
@Slf4j
@Service
@RequiredArgsConstructor
public class TenantService {
    private final TenantRepository tenantRepository;
    private final MembershipClient membershipClient;
    private final StringRedisTemplate redisTemplate;
    private  final ObjectMapper objectMapper;
    private final TenantMapper tenantMapper;
    private final TenantCacheEvictor cacheEvictor;
    private final BrandService brandService;
    private final ObjectProvider<SubscriptionService> subscriptionServiceProvider;
    private static final String REDIS_CONFIG_PREFIX = TenantCacheKeys.CONFIG_PREFIX;

    public WorkspaceConfigDto getWorkspaceSettings(String tenantId) {
        String cacheKey = REDIS_CONFIG_PREFIX + tenantId;
        try{
            String cacheJson=redisTemplate.opsForValue().get(cacheKey);
            if(cacheJson !=null && !cacheJson.isEmpty()){
                WorkspaceConfigDto cachedDto = objectMapper.readValue(cacheJson, WorkspaceConfigDto.class);
                if (cachedDto.getAppId() != null && !cachedDto.getAppId().isBlank()) {
                    return cachedDto;
                }
            }
        } catch (Exception e) {
            log.warn("Redis read error for key {}: {}", cacheKey, e.getMessage());
        }
        Tenant tenant=tenantRepository.findById(tenantId).orElseThrow(() -> new RuntimeException("Workspace not found"));
        if (tenant.getAppId() == null || tenant.getAppId().isBlank()) {
            tenant.setAppId(generateAppId());
            tenant = tenantRepository.save(tenant);
        }
        WorkspaceConfigDto dto=tenantMapper.toWorkspaceConfigDto(tenant);
        cacheConfig(cacheKey, dto);
        return dto;
    }

    public TenantStatus getStatus(String tenantId) {
        return tenantRepository.findById(tenantId)
                .map(Tenant::getStatus)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Workspace not found"));
    }

    @Transactional
    public WorkspaceConfigDto updateWorkspaceSettings(String tenantId, UpdateWorkspaceSettingsRequest request) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new RuntimeException("Workspace not found"));
        String timezone = request.getTimezone() == null ? null : request.getTimezone().trim();
        if (timezone != null && !Objects.equals(timezone, tenant.getTimezone())) {
            if (!ZoneId.getAvailableZoneIds().contains(timezone)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "INVALID_WORKSPACE_TIMEZONE: Choose a valid time zone.");
            }
            tenant.setTimezone(timezone);
        }
        if (request.getName() != null && !request.getName().isBlank()) {
            tenant.setName(request.getName());
        }
        if (request.getCustomerFacingName() != null) {
            tenant.setCustomerFacingName(request.getCustomerFacingName());
        }
        if (request.getEnableCompanies() != null) {
            tenant.setEnableCompanies(request.getEnableCompanies());
        }
        if (request.getPreventCompanyUpdates() != null) {
            tenant.setPreventCompanyUpdates(request.getPreventCompanyUpdates());
        }
        if (request.getEnableTestWorkspace() != null) {
            tenant.setEnableTestWorkspace(request.getEnableTestWorkspace());
        }
        if (request.getShowAttribution() != null) {
            tenant.setShowAttribution(request.getShowAttribution());
        }
        if (request.getDisableTeamMentions() != null) {
            tenant.setDisableTeamMentions(request.getDisableTeamMentions());
        }
        if (request.getHideCsatScores() != null) {
            tenant.setHideCsatScores(request.getHideCsatScores());
        }
        Tenant saved = tenantRepository.save(tenant);
        WorkspaceConfigDto dto = tenantMapper.toWorkspaceConfigDto(saved);
        cacheConfig(REDIS_CONFIG_PREFIX + tenantId, dto);
        return dto;
    }
    @Transactional
    public void deleteWorkspace(String tenantId, String confirmName) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Workspace not found"));
        if (confirmName == null || !tenant.getName().equalsIgnoreCase(confirmName.trim())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Confirmation name does not match workspace name");
        }
        scheduleForDeletion(tenantId);
    }

    @Transactional
    public TenantDeletionResult scheduleForDeletion(String tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Workspace not found"));

        if (tenant.getStatus() == TenantStatus.DELETING || tenant.getStatus() == TenantStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Tenant is already " + tenant.getStatus());
        }

        TenantStatus previousStatus = tenant.getStatus();
        tenant.setStatus(TenantStatus.DELETING);
        tenant.setDeleted(true);
        tenant.setDeletedAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(14));
        Tenant saved = tenantRepository.save(tenant);

        cacheEvictor.evictAfterCommit(REDIS_CONFIG_PREFIX + tenantId);
        cacheEvictor.evictAfterCommit(TenantCacheKeys.STATUS_PREFIX + tenantId);

        return new TenantDeletionResult(previousStatus, saved);
    }

private void cacheConfig(String cacheKey, WorkspaceConfigDto dto) {
        try{
            String json=objectMapper.writeValueAsString(dto);
            redisTemplate.opsForValue().set(cacheKey,json);

        }catch (Exception e) {
            log.error("Failed to cache workspace config to Redis", e);
        }
}

    @Transactional
    public Tenant save(TenantDTO tenant) {
        if (tenant.getName() == null || tenant.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "tenant name is required");
        }
        if (tenant.getCreatorUserId() == null || tenant.getCreatorUserId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "creatorUserId is required");
        }

        List<Tenant> existingUserTenants = getTenantsByUserId(tenant.getCreatorUserId());
        String newTenantNameTrimmed = tenant.getName().trim();
        for (Tenant existing : existingUserTenants) {
            if (existing.getName().trim().equalsIgnoreCase(newTenantNameTrimmed)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bạn đã tạo một workspace với tên này rồi");
            }
        }

        Tenant tenantEntity = new Tenant();
        tenantEntity.setName(tenant.getName());
        tenantEntity.setSlug(slugify(tenant.getName()) + "-" + UUID.randomUUID().toString().substring(0, 8));
        tenantEntity.setAppId(generateAppId());
        tenantEntity.setStatus(TenantStatus.ACTIVE);
        tenantEntity.setActiveMode(TenantMode.RAG_MODE);
        // Public onboarding input is a recommendation only; subscription entitlements own quotas.
        tenantEntity.setCompanySizeBand(tenant.getCompanySizeBand());
        tenantEntity.setExpectedAgents(tenant.getExpectedAgents() != null
                ? tenant.getExpectedAgents() : tenant.getMaxAgents());

        Tenant savedTenant = tenantRepository.save(tenantEntity);

        try {
            membershipClient.createTenantMember(new CreateTenantMemberRequest(
                    savedTenant.getId(),
                    tenant.getCreatorUserId(),
                    LocalDateTime.now(ZoneOffset.UTC)
            ));
        } catch (Exception ex) {
            tenantRepository.deleteById(savedTenant.getId());
            throw new IllegalStateException("Failed to create owner member for tenant", ex);
        }

        brandService.createDefaultBrand(savedTenant);
        SubscriptionService subscriptionService = subscriptionServiceProvider.getIfAvailable();
        if (subscriptionService != null) {
            subscriptionService.startDefaultTrial(savedTenant);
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

    private String generateAppId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 9).toLowerCase();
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
