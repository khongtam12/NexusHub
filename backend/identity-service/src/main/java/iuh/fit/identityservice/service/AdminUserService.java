package iuh.fit.identityservice.service;

import iuh.fit.identityservice.client.MembershipClient;
import iuh.fit.identityservice.dto.response.AdminUserDetailResponse;
import iuh.fit.identityservice.dto.response.AdminUserResponse;
import iuh.fit.identityservice.dto.response.TenantMembershipResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.security.AdminActor;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final UserRepository userRepository;
    private final UserRefreshTokenRepository refreshTokenRepository;
    private final AdminAuditService auditService;
    private final MembershipClient membershipClient;

    @Transactional(readOnly = true)
    public Page<AdminUserResponse> search(String query, UserStatus status, SystemRole systemRole,
            Pageable pageable) {
        return userRepository.findAll(filter(query, status, systemRole), pageable)
                .map(AdminUserResponse::from);
    }

    @Transactional(readOnly = true)
    public AdminUserDetailResponse getById(String userId) {
        AdminUserResponse user = userRepository.findById(userId)
                .map(AdminUserResponse::from)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED));

        // membership-service chết thì vẫn phải xem được thông tin user — phần tenant để
        // rỗng kèm cờ báo suy giảm, không để cả endpoint hỏng theo.
        try {
            List<TenantMembershipResponse> memberships =
                    membershipClient.getMembershipsByUserId(userId);
            return new AdminUserDetailResponse(
                    user, memberships != null ? memberships : List.of(), false);
        } catch (Exception e) {
            log.warn("Không lấy được membership của userId={} từ membership-service: {}",
                    userId, e.getMessage());
            return new AdminUserDetailResponse(user, List.of(), true);
        }
    }

    private Specification<User> filter(String query, UserStatus status, SystemRole systemRole) {
        return (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("email")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("firstName"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("lastName"), "")), pattern)));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (systemRole != null) {
                predicates.add(cb.equal(root.get("systemRole"), systemRole));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    @Transactional
    public AdminUserResponse changeSystemRole(String targetUserId, SystemRole newRole,
            String reason, AdminActor actor) {
        if (targetUserId.equals(actor.userId())) {
            throw new AppException(ErrorCode.ADMIN_CANNOT_CHANGE_OWN_ROLE);
        }

        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED));

        SystemRole previousRole = target.getSystemRole();
        if (previousRole == SystemRole.SUPER_ADMIN && newRole != SystemRole.SUPER_ADMIN
                && userRepository.countBySystemRole(SystemRole.SUPER_ADMIN) <= 1) {
            throw new AppException(ErrorCode.ADMIN_LAST_SUPER_ADMIN);
        }

        target.setSystemRole(newRole);
        User saved = userRepository.save(target);

        // Thu hồi quyền phải có hiệu lực ngay: scope nằm trong access token nên nếu không
        // huỷ refresh token, người bị hạ cấp vẫn gia hạn được token mang scope cũ.
        // Cấp thêm quyền thì không cần — chấp nhận độ trễ tối đa một vòng đời access token.
        if (isDowngrade(previousRole, newRole)) {
            refreshTokenRepository.revokeAllByUserId(targetUserId);
        }

        auditService.record(AdminAuditLog.builder()
                .action(AdminAuditAction.CHANGE_SYSTEM_ROLE)
                .targetType("USER")
                .targetId(targetUserId)
                .valueBefore(previousRole.name())
                .valueAfter(newRole.name())
                .reason(reason)
                .outcome(AdminAuditOutcome.SUCCESS)
                .build(), actor);

        log.info("System role changed for userId={} from {} to {} by {}",
                targetUserId, previousRole, newRole, actor.email());
        return AdminUserResponse.from(saved);
    }

    @Transactional
    public AdminUserResponse changeStatus(String targetUserId, UserStatus newStatus,
            String reason, AdminActor actor) {
        if (newStatus != UserStatus.ACTIVE && newStatus != UserStatus.SUSPENDED) {
            throw new AppException(ErrorCode.ADMIN_UNSUPPORTED_STATUS);
        }
        if (targetUserId.equals(actor.userId())) {
            throw new AppException(ErrorCode.ADMIN_CANNOT_CHANGE_OWN_STATUS);
        }

        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED));

        UserStatus previousStatus = target.getStatus();
        target.setStatus(newStatus);
        User saved = userRepository.save(target);

        // Khoá tài khoản mà không thu hồi refresh token thì người bị khoá vẫn dùng tiếp
        // được tới 7 ngày. Access token đang cầm vẫn sống tối đa một vòng đời (15 phút).
        if (newStatus == UserStatus.SUSPENDED) {
            refreshTokenRepository.revokeAllByUserId(targetUserId);
        }

        auditService.record(AdminAuditLog.builder()
                .action(newStatus == UserStatus.SUSPENDED
                        ? AdminAuditAction.SUSPEND_USER
                        : AdminAuditAction.ACTIVATE_USER)
                .targetType("USER")
                .targetId(targetUserId)
                .valueBefore(previousStatus.name())
                .valueAfter(newStatus.name())
                .reason(reason)
                .outcome(AdminAuditOutcome.SUCCESS)
                .build(), actor);

        log.info("User status changed for userId={} from {} to {} by {}",
                targetUserId, previousStatus, newStatus, actor.email());
        return AdminUserResponse.from(saved);
    }

    /**
     * Thu hồi mọi refresh token của user. Access token đang cầm vẫn sống tối đa một
     * vòng đời (15 phút) — buộc đăng xuất chặn việc gia hạn, không thu hồi tức thì.
     */
    @Transactional
    public void forceLogout(String targetUserId, String reason, AdminActor actor) {
        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED));

        refreshTokenRepository.revokeAllByUserId(targetUserId);

        auditService.record(AdminAuditLog.builder()
                .action(AdminAuditAction.FORCE_LOGOUT)
                .targetType("USER")
                .targetId(targetUserId)
                .reason(reason)
                .outcome(AdminAuditOutcome.SUCCESS)
                .build(), actor);

        log.info("Forced logout for userId={} ({}) by {}",
                targetUserId, target.getEmail(), actor.email());
    }

    private boolean isDowngrade(SystemRole previous, SystemRole next) {
        return rank(next) < rank(previous);
    }

    private int rank(SystemRole role) {
        return switch (role) {
            case USER -> 0;
            case SUPPORT_ADMIN -> 1;
            case SUPER_ADMIN -> 2;
        };
    }
}
