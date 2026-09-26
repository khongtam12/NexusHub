package iuh.fit.identityservice.service;

import iuh.fit.identityservice.util.EmailNormalizer;
import iuh.fit.identityservice.client.MembershipClient;
import iuh.fit.identityservice.dto.response.AdminUserDetailResponse;
import iuh.fit.identityservice.dto.response.AdminUserResponse;
import iuh.fit.identityservice.dto.response.AdminUserStatsResponse;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final UserRepository userRepository;
    private final UserRefreshTokenRepository refreshTokenRepository;
    private final AdminAuditService auditService;
    private final MembershipClient membershipClient;
    private final PasswordEncoder passwordEncoder;
    private final TokenRevocationService tokenRevocationService;
    private final PasswordResetService passwordResetService;

    @Transactional(readOnly = true)
    public AdminUserStatsResponse stats() {
        return stats(LocalDateTime.now(ZoneOffset.UTC));
    }

    AdminUserStatsResponse stats(LocalDateTime now) {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (UserStatus status : UserStatus.values()) {
            byStatus.put(status.name(), userRepository.countByStatus(status));
        }
        Map<String, Long> byRole = new LinkedHashMap<>();
        for (SystemRole role : SystemRole.values()) {
            byRole.put(role.name(), userRepository.countBySystemRole(role));
        }
        return new AdminUserStatsResponse(
                userRepository.count(),
                byStatus,
                byRole,
                userRepository.countByCreatedAtAfter(now.minusDays(7)),
                userRepository.countByCreatedAtAfter(now.minusDays(30)));
    }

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

        // Vai trò hệ thống chỉ đổi được TRONG nhóm vận hành. Tài khoản khách hàng không có
        // đường lên admin, và tài khoản admin không bị hạ xuống khách hàng — muốn thu hồi
        // quyền vận hành thì khoá tài khoản đó (changeStatus).
        if (!isAdminRole(newRole)) {
            throw new AppException(ErrorCode.ADMIN_ROLE_NOT_ADMIN);
        }
        SystemRole previousRole = target.getSystemRole();
        if (!isAdminRole(previousRole)) {
            throw new AppException(ErrorCode.ADMIN_TARGET_NOT_ADMIN);
        }

        boolean losesAnActiveSuperAdmin = previousRole == SystemRole.SUPER_ADMIN
                && newRole != SystemRole.SUPER_ADMIN
                && target.getStatus() == UserStatus.ACTIVE;
        if (losesAnActiveSuperAdmin && countActiveSuperAdmins() <= 1) {
            throw new AppException(ErrorCode.ADMIN_LAST_SUPER_ADMIN);
        }

        target.setSystemRole(newRole);
        User saved = userRepository.save(target);

        // Thu hồi quyền phải có hiệu lực ngay: scope nằm trong access token nên phải huỷ cả
        // refresh token (chặn gia hạn) lẫn access token đang cầm (cờ thu hồi ở gateway).
        // Cấp thêm quyền thì không cần — chấp nhận độ trễ tối đa một vòng đời access token.
        if (previousRole == SystemRole.SUPER_ADMIN && newRole == SystemRole.SUPPORT_ADMIN) {
            refreshTokenRepository.revokeAllByUserId(targetUserId);
            tokenRevocationService.revokeSessionsIssuedUntilNow(targetUserId);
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

        // Khoá nốt SUPER_ADMIN đang hoạt động cuối cùng sẽ làm cả hệ thống mất quyền vận
        // hành vĩnh viễn, vì không còn ai cấp lại quyền được nữa.
        boolean losesAnActiveSuperAdmin = target.getSystemRole() == SystemRole.SUPER_ADMIN
                && previousStatus == UserStatus.ACTIVE
                && newStatus != UserStatus.ACTIVE;
        if (losesAnActiveSuperAdmin && countActiveSuperAdmins() <= 1) {
            throw new AppException(ErrorCode.ADMIN_LAST_SUPER_ADMIN);
        }

        target.setStatus(newStatus);
        User saved = userRepository.save(target);

        // Khoá tài khoản mà không thu hồi refresh token thì người bị khoá vẫn dùng tiếp
        // được tới 7 ngày; access token đang cầm bị chặn ngay ở gateway qua cờ thu hồi.
        if (newStatus == UserStatus.SUSPENDED) {
            refreshTokenRepository.revokeAllByUserId(targetUserId);
            tokenRevocationService.revokeSessionsIssuedUntilNow(targetUserId);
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
     * Thu hồi mọi refresh token (chặn gia hạn) và đánh dấu access token đang cầm là vô hiệu ở
     * gateway, nên phiên bị cắt ngay ở request kế tiếp. Người dùng vẫn đăng nhập lại được.
     */
    @Transactional
    public void forceLogout(String targetUserId, String reason, AdminActor actor) {
        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED));

        refreshTokenRepository.revokeAllByUserId(targetUserId);
        tokenRevocationService.revokeSessionsIssuedUntilNow(targetUserId);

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

    /**
     * Gửi mã đặt lại mật khẩu tới email của user. Admin không bao giờ thấy mã hay mật khẩu mới, nên
     * đây là thao tác hỗ trợ như buộc đăng xuất và SUPPORT_ADMIN cũng được làm. Tài khoản admin bị
     * loại trừ: một admin không được mở đường đổi mật khẩu của admin khác.
     */
    @Transactional
    public void sendPasswordReset(String targetUserId, String reason, AdminActor actor) {
        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED));
        if (target.getSystemRole() != SystemRole.USER) {
            throw new AppException(ErrorCode.PASSWORD_RESET_TARGET_ADMIN);
        }

        passwordResetService.issueForAdmin(target);

        auditService.record(AdminAuditLog.builder()
                .action(AdminAuditAction.SEND_PASSWORD_RESET)
                .targetType("USER")
                .targetId(targetUserId)
                .reason(reason)
                .outcome(AdminAuditOutcome.SUCCESS)
                .build(), actor);

        log.info("Password reset code sent for userId={} ({}) by {}",
                targetUserId, target.getEmail(), actor.email());
    }

    /**
     * Tạo một tài khoản vận hành mới. Đây là đường DUY NHẤT để có thêm admin ngoài seeder —
     * không có đường nào biến tài khoản khách hàng sẵn có thành admin.
     */
    @Transactional
    public AdminUserResponse createAdminAccount(String email, String rawPassword, String firstName,
            String lastName, SystemRole systemRole, String reason, AdminActor actor) {
        if (!isAdminRole(systemRole)) {
            throw new AppException(ErrorCode.ADMIN_ROLE_NOT_ADMIN);
        }

        String normalizedEmail = EmailNormalizer.normalize(email);
        if (userRepository.findUserByEmail(normalizedEmail).isPresent()) {
            throw new AppException(ErrorCode.USER_EMAIL_EXISTED);
        }

        User created = userRepository.save(User.builder()
                .email(normalizedEmail)
                .password(passwordEncoder.encode(rawPassword))
                .firstName(firstName)
                .lastName(lastName)
                .status(UserStatus.ACTIVE)
                .systemRole(systemRole)
                .build());

        auditService.record(AdminAuditLog.builder()
                .action(AdminAuditAction.CREATE_ADMIN_ACCOUNT)
                .targetType("USER")
                .targetId(created.getId())
                .valueAfter(systemRole.name())
                .reason(reason)
                .outcome(AdminAuditOutcome.SUCCESS)
                .build(), actor);

        log.info("Admin account {} created with role {} by {}", normalizedEmail, systemRole, actor.email());
        return AdminUserResponse.from(created);
    }

    private boolean isAdminRole(SystemRole role) {
        return role == SystemRole.SUPPORT_ADMIN || role == SystemRole.SUPER_ADMIN;
    }

    private long countActiveSuperAdmins() {
        return userRepository.countBySystemRoleAndStatus(SystemRole.SUPER_ADMIN, UserStatus.ACTIVE);
    }
}
