package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.exception.AppException;
import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MemberAccessService {

    private static final String SETTINGS_MODULE = "settings";
    private static final String TEAMMATES_PERMISSION = "settings:teammates";

    private final MemberRepository memberRepository;
    private final AuthorizationService authorizationService;

    public TenantMember requireActiveMember(String tenantId, String userId) {
        if (isBlank(tenantId) || isBlank(userId)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        TenantMember member = memberRepository.findByTenantIdAndUserId(tenantId, userId)
                .orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
        if (member.getStatus() != MembershipStatus.ACTIVE) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return member;
    }

    public TenantMember requireTeamManager(String tenantId, String userId) {
        TenantMember member = requireActiveMember(tenantId, userId);
        if (!isAdmin(member) && !authorizationService.hasPermission(member, SETTINGS_MODULE, TEAMMATES_PERMISSION)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return member;
    }

    public TenantMember requireOwner(String tenantId, String userId) {
        TenantMember member = requireActiveMember(tenantId, userId);
        if (member.getRole() != MembershipRole.OWNER) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return member;
    }

    public void requireAssignableRole(TenantMember caller, MembershipRole role) {
        if (role == MembershipRole.OWNER) {
            throw new AppException(ErrorCode.OWNER_ROLE_NOT_ASSIGNABLE);
        }
        if (role == MembershipRole.ADMIN && !isAdmin(caller)) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
    }

    public boolean isAdmin(TenantMember member) {
        return member.getRole() == MembershipRole.OWNER || member.getRole() == MembershipRole.ADMIN;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
