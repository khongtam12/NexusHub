package iuh.fit.identityservice.config;

import iuh.fit.identityservice.util.EmailNormalizer;
import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.security.AdminActor;
import iuh.fit.identityservice.service.AdminAuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner implements ApplicationRunner {

    private final UserRepository userRepository;
    private final AdminAuditService auditService;
    private final PasswordEncoder passwordEncoder;

    @Value("${admin.bootstrap.email:}")
    private String bootstrapEmail;

    @Value("${admin.bootstrap.password:}")
    private String bootstrapPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (isBlank(bootstrapEmail) || isBlank(bootstrapPassword)) {
            log.info("Chưa cấu hình admin.bootstrap.email/password, bỏ qua bootstrap tài khoản vận hành");
            return;
        }

        String email = EmailNormalizer.normalize(bootstrapEmail);
        Optional<User> existing = userRepository.findUserByEmail(email);

        if (existing.isPresent()) {
            User user = existing.get();
            if (user.getSystemRole() == SystemRole.USER) {
                log.error("Email {} đang là tài khoản khách hàng nên KHÔNG được nâng thành admin. "
                        + "Hãy đặt admin.bootstrap.email sang một email chưa từng dùng trong hệ thống.", email);
                return;
            }
            log.info("Tài khoản vận hành {} đã tồn tại với vai trò {}, không cần bootstrap",
                    email, user.getSystemRole());
            return;
        }

        User admin = userRepository.save(User.builder()
                .email(email)
                .password(passwordEncoder.encode(bootstrapPassword))
                .firstName("Platform")
                .lastName("Admin")
                .status(UserStatus.ACTIVE)
                .systemRole(SystemRole.SUPER_ADMIN)
                .build());

        auditService.record(AdminAuditLog.builder()
                .action(AdminAuditAction.BOOTSTRAP_SUPER_ADMIN)
                .targetType("USER")
                .targetId(admin.getId())
                .valueAfter(SystemRole.SUPER_ADMIN.name())
                .reason("Tạo tài khoản vận hành đầu tiên từ cấu hình admin.bootstrap")
                .outcome(AdminAuditOutcome.SUCCESS)
                .build(), AdminActor.SYSTEM);

        log.warn("Đã tạo tài khoản vận hành đầu tiên: {}. Hãy đổi mật khẩu ngay sau lần đăng nhập đầu.", email);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
