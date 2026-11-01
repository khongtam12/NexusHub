package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.client.IdentityClient;
import iuh.fit.membershipservice.dto.response.OwnerEventResponse;
import iuh.fit.membershipservice.dto.response.UserResponse;
import iuh.fit.membershipservice.dto.response.WorkspaceOwnerResponse;
import iuh.fit.membershipservice.exception.AppException;
import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.OwnerEventAction;
import iuh.fit.membershipservice.model.SeatType;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.model.WorkspaceOwnerEvent;
import iuh.fit.membershipservice.repository.MemberRepository;
import iuh.fit.membershipservice.repository.WorkspaceOwnerEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkspaceOwnerService {

    private static final String USER_ACTIVE = "ACTIVE";

    private final MemberRepository memberRepository;
    private final WorkspaceOwnerEventRepository eventRepository;
    private final MemberAccessService memberAccessService;
    private final MemberCacheEvictor memberCacheEvictor;
    private final WorkspaceOwnerNotifier notifier;
    private final IdentityClient identityClient;

    @Transactional(readOnly = true)
    public List<WorkspaceOwnerResponse> listOwners(String tenantId, String callerId) {
        memberAccessService.requireActiveMember(tenantId, callerId);
        return memberRepository.findByTenantIdAndRole(tenantId, MembershipRole.OWNER).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<OwnerEventResponse> listHistory(String tenantId, String callerId) {
        memberAccessService.requireOwner(tenantId, callerId);
        Map<String, String> names = new HashMap<>();
        return eventRepository.findTop50ByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(event -> new OwnerEventResponse(
                        event.getId(),
                        event.getAction().name(),
                        names.computeIfAbsent(event.getActorUserId(), this::displayName),
                        names.computeIfAbsent(event.getTargetUserId(), this::displayName),
                        event.getCreatedAt()))
                .toList();
    }

    @Transactional
    public WorkspaceOwnerResponse addOwner(String tenantId, String callerId, String memberId) {
        List<TenantMember> owners = memberRepository.lockOwners(tenantId);
        TenantMember caller = memberAccessService.requireOwner(tenantId, callerId);
        TenantMember target = requireEligibleMember(tenantId, memberId);

        target.setRole(MembershipRole.OWNER);
        memberRepository.save(target);

        List<String> ownerIds = new ArrayList<>(userIds(owners));
        finish(tenantId, caller, target, OwnerEventAction.PROMOTED, ownerIds);
        return toResponse(target);
    }

    @Transactional
    public void removeOwner(String tenantId, String callerId, String memberId) {
        List<TenantMember> owners = memberRepository.lockOwners(tenantId);
        TenantMember caller = memberAccessService.requireOwner(tenantId, callerId);
        TenantMember target = owners.stream()
                .filter(owner -> owner.getId().equals(memberId))
                .findFirst()
                .orElseThrow(() -> new AppException(ErrorCode.NOT_AN_OWNER));

        boolean keepsAnActiveOwner = owners.stream()
                .anyMatch(owner -> !owner.getId().equals(memberId) && owner.getStatus() == MembershipStatus.ACTIVE);
        if (!keepsAnActiveOwner) {
            throw new AppException(ErrorCode.LAST_OWNER);
        }

        demote(target);
        finish(tenantId, caller, target, OwnerEventAction.REMOVED, userIds(owners));
    }

    @Transactional
    public WorkspaceOwnerResponse transferOwnership(String tenantId, String callerId, String memberId) {
        List<TenantMember> owners = memberRepository.lockOwners(tenantId);
        TenantMember caller = memberAccessService.requireOwner(tenantId, callerId);
        TenantMember target = requireEligibleMember(tenantId, memberId);

        target.setRole(MembershipRole.OWNER);
        memberRepository.save(target);
        demote(caller);

        memberCacheEvictor.evictAfterCommit(tenantId, caller.getUserId());
        finish(tenantId, caller, target, OwnerEventAction.TRANSFERRED, userIds(owners));
        return toResponse(target);
    }

    private TenantMember requireEligibleMember(String tenantId, String memberId) {
        TenantMember target = memberRepository.findById(memberId == null ? "" : memberId)
                .filter(member -> tenantId.equals(member.getTenantId()))
                .orElseThrow(() -> new AppException(ErrorCode.MEMBER_NOT_EXISTED));
        if (target.getRole() == MembershipRole.OWNER) {
            throw new AppException(ErrorCode.ALREADY_OWNER);
        }
        UserResponse user = identityClient.findUserById(target.getUserId());
        if (target.getStatus() != MembershipStatus.ACTIVE
                || target.getSeatType() == SeatType.LITE_SEAT
                || user == null
                || !USER_ACTIVE.equals(user.getStatus())) {
            throw new AppException(ErrorCode.MEMBER_NOT_ELIGIBLE);
        }
        return target;
    }

    private void demote(TenantMember member) {
        member.setRole(MembershipRole.ADMIN);
        member.setCustomPermissions(null);
        member.setCustomRole(null);
        memberRepository.save(member);
    }

    private void finish(String tenantId, TenantMember caller, TenantMember target, OwnerEventAction action,
            List<String> ownerUserIds) {
        eventRepository.save(WorkspaceOwnerEvent.builder()
                .tenantId(tenantId)
                .actorUserId(caller.getUserId())
                .targetUserId(target.getUserId())
                .action(action)
                .build());
        memberCacheEvictor.evictAfterCommit(tenantId, target.getUserId());
        notifier.notifyAfterCommit(tenantId, caller.getUserId(), target.getUserId(), action, ownerUserIds);
        log.info("Workspace owner change: tenant={} action={} actor={} target={}",
                tenantId, action, caller.getUserId(), target.getUserId());
    }

    private List<String> userIds(List<TenantMember> members) {
        return members.stream().map(TenantMember::getUserId).toList();
    }

    private WorkspaceOwnerResponse toResponse(TenantMember member) {
        UserResponse user = findUser(member.getUserId());
        return new WorkspaceOwnerResponse(
                member.getId(),
                member.getUserId(),
                WorkspaceOwnerNames.of(user),
                user != null ? user.getEmail() : null,
                user != null ? user.getAvatarUrl() : null,
                member.getStatus().name(),
                member.getJoinedAt());
    }

    private String displayName(String userId) {
        return WorkspaceOwnerNames.of(findUser(userId));
    }

    private UserResponse findUser(String userId) {
        try {
            return identityClient.findUserById(userId);
        } catch (RuntimeException e) {
            log.warn("Could not read user {}: {}", userId, e.getMessage());
            return null;
        }
    }
}
