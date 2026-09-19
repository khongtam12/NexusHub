package iuh.fit.identityservice.config;

import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.service.AdminAuditService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@DataJpaTest
@Import(AdminAuditService.class)
@ActiveProfiles("test")
class AdminBootstrapRunnerTest {

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private AdminAuditService auditService;
    @Autowired
    private AdminAuditLogRepository auditLogRepository;

    @Test
    void promotesConfiguredUserToSuperAdmin() {
        User user = saveUser("boss@nexushub.test");

        runnerFor("boss@nexushub.test").run(null);

        assertThat(userRepository.findById(user.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.SUPER_ADMIN);

        List<AdminAuditLog> logs = auditLogRepository.findAll();
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getAction()).isEqualTo(AdminAuditAction.BOOTSTRAP_SUPER_ADMIN);
        assertThat(logs.get(0).getActorEmail()).isEqualTo("system");
    }

    @Test
    void isIdempotentAcrossRestarts() {
        saveUser("boss@nexushub.test");
        AdminBootstrapRunner runner = runnerFor("boss@nexushub.test");

        runner.run(null);
        runner.run(null);

        assertThat(userRepository.findUserByEmail("boss@nexushub.test").orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.SUPER_ADMIN);
        // Lần chạy thứ hai không được ghi thêm vết: không có gì thay đổi để ghi.
        assertThat(auditLogRepository.findAll()).hasSize(1);
    }

    @Test
    void doesNotFailWhenConfiguredEmailHasNoAccount() {
        AdminBootstrapRunner runner = runnerFor("chua-dang-ky@nexushub.test");

        assertThatCode(() -> runner.run(null)).doesNotThrowAnyException();
        assertThat(auditLogRepository.findAll()).isEmpty();
    }

    @Test
    void skipsWhenNotConfigured() {
        saveUser("boss@nexushub.test");

        runnerFor("").run(null);

        assertThat(userRepository.findUserByEmail("boss@nexushub.test").orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.USER);
        assertThat(auditLogRepository.findAll()).isEmpty();
    }

    @Test
    void trimsConfiguredEmail() {
        saveUser("boss@nexushub.test");

        runnerFor("  boss@nexushub.test  ").run(null);

        assertThat(userRepository.findUserByEmail("boss@nexushub.test").orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.SUPER_ADMIN);
    }

    private AdminBootstrapRunner runnerFor(String email) {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(userRepository, auditService);
        ReflectionTestUtils.setField(runner, "bootstrapEmail", email);
        return runner;
    }

    private User saveUser(String email) {
        return userRepository.save(User.builder()
                .email(email)
                .password("hashed")
                .build());
    }
}
