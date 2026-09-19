package iuh.fit.identityservice.config;

import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.security.AdminActor;
import iuh.fit.identityservice.service.AdminAuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Tạo SUPER_ADMIN đầu tiên. Không có bước này thì hệ thống bế tắc: cần SUPER_ADMIN
 * để cấp quyền SUPER_ADMIN. Chạy mỗi lần khởi động nên bắt buộc phải idempotent,
 * và không được làm sập ứng dụng khi cấu hình thiếu hoặc email chưa tồn tại.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner implements ApplicationRunner {

    private final UserRepository userRepository;
    private final AdminAuditService auditService;

    @Value("${admin.bootstrap.email:}")
    private String bootstrapEmail;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (bootstrapEmail == null || bootstrapEmail.isBlank()) {
            log.info("admin.bootstrap.email chưa được cấu hình, bỏ qua bootstrap SUPER_ADMIN");
            return;
        }

        String email = bootstrapEmail.trim();
        Optional<User> found = userRepository.findUserByEmail(email);
        if (found.isEmpty()) {
            log.warn("Không tìm thấy user {} để bootstrap SUPER_ADMIN. "
                    + "Hãy đăng ký tài khoản này rồi khởi động lại service.", email);
            return;
        }

        User user = found.get();
        if (user.getSystemRole() == SystemRole.SUPER_ADMIN) {
            log.info("User {} đã là SUPER_ADMIN, không cần bootstrap", email);
            return;
        }

        SystemRole previousRole = user.getSystemRole();
        user.setSystemRole(SystemRole.SUPER_ADMIN);
        userRepository.save(user);

        auditService.record(AdminAuditLog.builder()
                .action(AdminAuditAction.BOOTSTRAP_SUPER_ADMIN)
                .targetType("USER")
                .targetId(user.getId())
                .valueBefore(previousRole.name())
                .valueAfter(SystemRole.SUPER_ADMIN.name())
                .reason("Bootstrap từ cấu hình admin.bootstrap.email")
                .outcome(AdminAuditOutcome.SUCCESS)
                .build(), AdminActor.SYSTEM);

        log.warn("Đã nâng {} lên SUPER_ADMIN qua bootstrap", email);
    }
}
