package iuh.fit.identityservice.service;

import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.security.AdminActor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import(AdminAuditService.class)
@ActiveProfiles("test")
class AdminAuditServiceTest {

    private static final AdminActor ADMIN =
            new AdminActor("admin-1", "admin@nexushub.test", SystemRole.SUPER_ADMIN);

    @Autowired
    private AdminAuditService auditService;

    @Test
    void recordFillsActorAndTimestamp() {
        AdminAuditLog saved = auditService.record(AdminAuditLog.builder()
                .action(AdminAuditAction.CHANGE_SYSTEM_ROLE)
                .targetType("USER")
                .targetId("user-9")
                .valueBefore("USER")
                .valueAfter("SUPPORT_ADMIN")
                .reason("promote for support rota")
                .outcome(AdminAuditOutcome.SUCCESS)
                .build(), ADMIN);

        assertThat(saved.getId()).isNotBlank();
        assertThat(saved.getActorUserId()).isEqualTo("admin-1");
        assertThat(saved.getActorEmail()).isEqualTo("admin@nexushub.test");
        assertThat(saved.getActorRole()).isEqualTo(SystemRole.SUPER_ADMIN);
        assertThat(saved.getCreatedAt()).isNotNull();
    }

    @Test
    void recordWorksWithoutHttpRequestContext() {
        AdminAuditLog saved = auditService.record(AdminAuditLog.builder()
                .action(AdminAuditAction.BOOTSTRAP_SUPER_ADMIN)
                .targetType("USER")
                .targetId("user-1")
                .outcome(AdminAuditOutcome.SUCCESS)
                .build(), AdminActor.SYSTEM);

        assertThat(saved.getActorEmail()).isEqualTo("system");
        assertThat(saved.getActorUserId()).isNull();
        assertThat(saved.getIpAddress()).isNull();
    }

    @Test
    void recordsDeniedAttempts() {
        auditService.record(AdminAuditLog.builder()
                .action(AdminAuditAction.ADMIN_ACCESS_DENIED)
                .targetType("ENDPOINT")
                .targetId("/api/v1/admin/users")
                .outcome(AdminAuditOutcome.DENIED)
                .build(), new AdminActor("user-2", "user@nexushub.test", SystemRole.USER));

        Page<AdminAuditLog> denied = auditService.search(null, AdminAuditAction.ADMIN_ACCESS_DENIED,
                null, null, PageRequest.of(0, 10));

        assertThat(denied.getTotalElements()).isEqualTo(1);
        assertThat(denied.getContent().get(0).getOutcome()).isEqualTo(AdminAuditOutcome.DENIED);
    }

    @Test
    void searchFiltersByActorActionAndTimeRange() {
        auditService.record(AdminAuditLog.builder()
                .action(AdminAuditAction.SUSPEND_USER)
                .targetType("USER").targetId("user-3")
                .outcome(AdminAuditOutcome.SUCCESS)
                .build(), ADMIN);
        auditService.record(AdminAuditLog.builder()
                .action(AdminAuditAction.FORCE_LOGOUT)
                .targetType("USER").targetId("user-4")
                .outcome(AdminAuditOutcome.SUCCESS)
                .build(), new AdminActor("admin-2", "second@nexushub.test", SystemRole.SUPPORT_ADMIN));

        assertThat(auditService.search("admin-1", null, null, null, PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(1);
        assertThat(auditService.search(null, AdminAuditAction.FORCE_LOGOUT, null, null, PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(1);
        assertThat(auditService.search(null, null, LocalDateTime.now(ZoneOffset.UTC).plusMinutes(1), null,
                PageRequest.of(0, 10)).getTotalElements()).isZero();
        assertThat(auditService.search(null, null, null, null, PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(2);
    }

    @Test
    void searchPaginates() {
        for (int i = 0; i < 5; i++) {
            auditService.record(AdminAuditLog.builder()
                    .action(AdminAuditAction.FORCE_LOGOUT)
                    .targetType("USER").targetId("user-" + i)
                    .outcome(AdminAuditOutcome.SUCCESS)
                    .build(), ADMIN);
        }

        Page<AdminAuditLog> firstPage = auditService.search(null, null, null, null, PageRequest.of(0, 2));

        assertThat(firstPage.getTotalElements()).isEqualTo(5);
        assertThat(firstPage.getTotalPages()).isEqualTo(3);
        assertThat(firstPage.getContent()).hasSize(2);
    }
}
