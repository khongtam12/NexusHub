package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.request.SlaPolicyRequest;
import iuh.fit.conversationservice.dto.response.SlaPolicyResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.mapper.SlaMapper;
import iuh.fit.conversationservice.model.SlaPolicy;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.repository.SlaPolicyRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * CRUD SLA policy. Permission (settings:general cho thao tác ghi) do api-gateway kiểm tra;
 * service đảm bảo dữ liệu hợp lệ: mỗi workspace tối đa một policy mặc định, mỗi team inbox
 * thuộc tối đa một policy. Sửa/xoá policy không ảnh hưởng hội thoại đã gắn (đã snapshot).
 */
@Service
@RequiredArgsConstructor
public class SlaPolicyService {

    static final int MAX_NAME_LENGTH = 100;
    /** 365 ngày. */
    static final int MAX_TARGET_MINUTES = 365 * 24 * 60;

    private final SlaPolicyRepository policyRepository;
    private final TeamInboxRepository teamInboxRepository;
    private final SlaMapper mapper;
    private final PlanEntitlementGuard planEntitlementGuard;

    @Transactional(readOnly = true)
    public List<SlaPolicyResponse> list(String tenantId) {
        return policyRepository.findAllForTenant(tenantId).stream().map(mapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public SlaPolicyResponse get(String tenantId, String id) {
        return mapper.toResponse(find(tenantId, id));
    }

    @Transactional
    public SlaPolicyResponse create(String tenantId, String userId, SlaPolicyRequest request) {
        planEntitlementGuard.requireFeature(tenantId, "SLA_POLICIES");
        SlaPolicy policy = SlaPolicy.builder().tenantId(tenantId).createdBy(userId).build();
        apply(tenantId, policy, request, null);
        policy.setUpdatedBy(userId);
        return mapper.toResponse(policyRepository.save(policy));
    }

    @Transactional
    public SlaPolicyResponse update(String tenantId, String userId, String id, SlaPolicyRequest request) {
        planEntitlementGuard.requireFeature(tenantId, "SLA_POLICIES");
        SlaPolicy policy = find(tenantId, id);
        apply(tenantId, policy, request, policy.getId());
        policy.setUpdatedBy(userId);
        return mapper.toResponse(policyRepository.save(policy));
    }

    @Transactional
    public void delete(String tenantId, String id) {
        policyRepository.delete(find(tenantId, id));
    }

    // ------------------------------------------------------------------ internals

    private SlaPolicy find(String tenantId, String id) {
        return policyRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new AppException(ErrorCode.SLA_POLICY_NOT_FOUND));
    }

    private void apply(String tenantId, SlaPolicy policy, SlaPolicyRequest request, String excludeId) {
        if (request == null) {
            throw new AppException(ErrorCode.SLA_POLICY_NAME_REQUIRED);
        }
        String name = normalizeName(request.getName());
        Integer firstResponse = validateTarget(request.getFirstResponseMinutes());
        Integer nextResponse = validateTarget(request.getNextResponseMinutes());
        Integer resolution = validateTarget(request.getResolutionMinutes());
        if (firstResponse == null && nextResponse == null && resolution == null) {
            throw new AppException(ErrorCode.SLA_POLICY_EMPTY);
        }
        if (policyRepository.existsDuplicateName(tenantId, name, excludeId)) {
            throw new AppException(ErrorCode.SLA_POLICY_NAME_DUPLICATED);
        }

        boolean isDefault = Boolean.TRUE.equals(request.getDefaultPolicy());
        Set<String> inboxIds = isDefault
                ? new LinkedHashSet<>()
                : normalizeInboxIds(tenantId, request.getInboxIds(), excludeId, policy.getInboxIds());
        if (!isDefault && inboxIds.isEmpty()) {
            throw new AppException(ErrorCode.SLA_POLICY_SCOPE_REQUIRED);
        }
        if (isDefault) {
            // Chỉ một policy mặc định cho mỗi workspace: bỏ cờ mặc định của policy khác.
            policyRepository.findByTenantIdAndDefaultPolicyTrue(tenantId).stream()
                    .filter(other -> !other.getId().equals(excludeId))
                    .forEach(other -> other.setDefaultPolicy(false));
        }

        policy.setName(name);
        policy.setDefaultPolicy(isDefault);
        policy.setFirstResponseMinutes(firstResponse);
        policy.setNextResponseMinutes(nextResponse);
        policy.setResolutionMinutes(resolution);
        policy.setBusinessHoursOnly(Boolean.TRUE.equals(request.getBusinessHoursOnly()));
        if (request.getActive() != null) {
            policy.setActive(request.getActive());
        }
        policy.getInboxes().clear();
        policy.getInboxes().addAll(inboxIds.stream().map(teamInboxRepository::getReferenceById).toList());
    }

    private static String normalizeName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()) {
            throw new AppException(ErrorCode.SLA_POLICY_NAME_REQUIRED);
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new AppException(ErrorCode.SLA_POLICY_NAME_TOO_LONG);
        }
        return name;
    }

    private static Integer validateTarget(Integer minutes) {
        if (minutes == null) {
            return null;
        }
        if (minutes < 1 || minutes > MAX_TARGET_MINUTES) {
            throw new AppException(ErrorCode.SLA_POLICY_INVALID_TARGET);
        }
        return minutes;
    }

    private Set<String> normalizeInboxIds(String tenantId, List<String> raw, String excludeId,
                                          Set<String> currentInboxIds) {
        Set<String> result = new LinkedHashSet<>();
        if (raw != null) {
            raw.stream().filter(id -> id != null && !id.isBlank()).map(String::trim).forEach(result::add);
        }
        if (result.isEmpty()) {
            return result;
        }
        Set<String> tenantInboxes = teamInboxRepository.findByTenantIdAndIsArchivedFalse(tenantId).stream()
                .map(TeamInbox::getId)
                .collect(Collectors.toCollection(HashSet::new));
        if (currentInboxIds != null) {
            tenantInboxes.addAll(currentInboxIds);
        }
        if (!tenantInboxes.containsAll(result)) {
            throw new AppException(ErrorCode.SLA_POLICY_INVALID_INBOX);
        }
        if (!policyRepository.findInboxesTakenByOtherPolicies(tenantId, result, excludeId).isEmpty()) {
            throw new AppException(ErrorCode.SLA_POLICY_INBOX_TAKEN);
        }
        return result;
    }
}
