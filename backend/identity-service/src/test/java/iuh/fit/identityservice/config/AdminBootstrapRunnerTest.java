package iuh.fit.identityservice.config;

import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.service.AdminAuditService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@DataJpaTest
@Import({AdminAuditService.class, BCryptPasswordEncoder.class})
@ActiveProfiles("test")
class AdminBootstrapRunnerTest {

    private static final String ADMIN_EMAIL = "ops@nexushub.test";
    private static final String ADMIN_PASSWORD = "BootstrapPass123!";

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private AdminAuditService auditService;
    @Autowired
    private AdminAuditLogRepository auditLogRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void createsDedicatedAdminAccountWhenEmailIsFree() {
        runnerFor(ADMIN_EMAIL, ADMIN_PASSWORD).run(null);

        User admin = userRepository.findUserByEmail(ADMIN_EMAIL).orElseThrow();
        assertThat(admin.getSystemRole()).isEqualTo(SystemRole.SUPER_ADMIN);
        assertThat(admin.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(admin.getLastActiveTenantId()).isNull();
        assertThat(admin.getPassword()).isNotEqualTo(ADMIN_PASSWORD);
        assertThat(passwordEncoder.matches(ADMIN_PASSWORD, admin.getPassword())).isTrue();

        List<AdminAuditLog> logs = auditLogRepository.findAll();
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getAction()).isEqualTo(AdminAuditAction.BOOTSTRAP_SUPER_ADMIN);
        assertThat(logs.get(0).getActorEmail()).isEqualTo("system");
    }

    @Test
    void isIdempotentAcrossRestarts() {
        AdminBootstrapRunner runner = runnerFor(ADMIN_EMAIL, ADMIN_PASSWORD);

        runner.run(null);
        runner.run(null);

        assertThat(userRepository.findAll()).hasSize(1);
        assertThat(auditLogRepository.findAll()).hasSize(1);
    }

    @Test
    void refusesToTurnAnExistingCustomerAccountIntoAnAdmin() {
        User customer = userRepository.save(User.builder()
                .email(ADMIN_EMAIL)
                .password("customer-hash")
                .status(UserStatus.ACTIVE)
                .build());

        runnerFor(ADMIN_EMAIL, ADMIN_PASSWORD).run(null);

        User unchanged = userRepository.findById(customer.getId()).orElseThrow();
        assertThat(unchanged.getSystemRole()).isEqualTo(SystemRole.USER);
        assertThat(unchanged.getPassword()).isEqualTo("customer-hash");
        assertThat(auditLogRepository.findAll()).isEmpty();
    }

    @Test
    void leavesAnExistingSupportAdminAlone() {
        userRepository.save(User.builder()
                .email(ADMIN_EMAIL)
                .password("existing-hash")
                .status(UserStatus.ACTIVE)
                .systemRole(SystemRole.SUPPORT_ADMIN)
                .build());

        runnerFor(ADMIN_EMAIL, ADMIN_PASSWORD).run(null);

        assertThat(userRepository.findUserByEmail(ADMIN_EMAIL).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.SUPPORT_ADMIN);
        assertThat(auditLogRepository.findAll()).isEmpty();
    }

    @Test
    void skipsWhenEmailNotConfigured() {
        runnerFor("", ADMIN_PASSWORD).run(null);

        assertThat(userRepository.findAll()).isEmpty();
    }

    @Test
    void skipsWhenPasswordNotConfigured() {
        runnerFor(ADMIN_EMAIL, "").run(null);

        assertThat(userRepository.findAll()).isEmpty();
    }

    @Test
    void doesNotCrashApplicationOnAnyBranch() {
        assertThatCode(() -> runnerFor("", "").run(null)).doesNotThrowAnyException();
        assertThatCode(() -> runnerFor(ADMIN_EMAIL, ADMIN_PASSWORD).run(null)).doesNotThrowAnyException();
    }

    @Test
    void trimsConfiguredEmail() {
        runnerFor("  " + ADMIN_EMAIL + "  ", ADMIN_PASSWORD).run(null);

        Optional<User> admin = userRepository.findUserByEmail(ADMIN_EMAIL);
        assertThat(admin).isPresent();
        assertThat(admin.get().getSystemRole()).isEqualTo(SystemRole.SUPER_ADMIN);
    }

    private AdminBootstrapRunner runnerFor(String email, String password) {
        AdminBootstrapRunner runner =
                new AdminBootstrapRunner(userRepository, auditService, passwordEncoder);
        ReflectionTestUtils.setField(runner, "bootstrapEmail", email);
        ReflectionTestUtils.setField(runner, "bootstrapPassword", password);
        return runner;
    }
}
