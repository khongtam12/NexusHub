package iuh.fit.identityservice.service;

import iuh.fit.identityservice.dto.response.AdminUserResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.security.AdminActor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final UserRepository userRepository;
    private final UserRefreshTokenRepository refreshTokenRepository;
    private final AdminAuditService auditService;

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
