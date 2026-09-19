package iuh.fit.identityservice.security;

import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminAuthorizationMatrixTest {

    private static final String SIGNER_KEY = AdminTestTokens.SIGNER_KEY;
    private static final String AUDIT_ENDPOINT = "/api/v1/admin/audit-logs";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AdminAuditLogRepository auditLogRepository;

    @BeforeEach
    void resetAudit() {
        auditLogRepository.deleteAll();
    }

    @Test
    void rejectsRequestWithoutToken() throws Exception {
        mockMvc.perform(get(AUDIT_ENDPOINT))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsPlainUser() throws Exception {
        mockMvc.perform(get(AUDIT_ENDPOINT).header("Authorization", bearer("user-1", "USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void allowsSupportAdminToRead() throws Exception {
        mockMvc.perform(get(AUDIT_ENDPOINT).header("Authorization", bearer("support-1", "SUPPORT_ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void allowsSuperAdminToRead() throws Exception {
        mockMvc.perform(get(AUDIT_ENDPOINT).header("Authorization", bearer("super-1", "SUPER_ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void deniesWriteForSupportAdminButNotForSuperAdmin() throws Exception {
        mockMvc.perform(post(AUDIT_ENDPOINT).header("Authorization", bearer("support-1", "SUPPORT_ADMIN")))
                .andExpect(status().isForbidden());

        // SUPER_ADMIN qua được tầng phân quyền; 405 chứng tỏ request đã tới tầng routing.
        mockMvc.perform(post(AUDIT_ENDPOINT).header("Authorization", bearer("super-1", "SUPER_ADMIN")))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void rejectsExpiredToken() throws Exception {
        String expired = token("super-1", "SUPER_ADMIN", SIGNER_KEY, Instant.now().minus(1, ChronoUnit.MINUTES));
        mockMvc.perform(get(AUDIT_ENDPOINT).header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() throws Exception {
        String forged = token("super-1", "SUPER_ADMIN",
                "a-completely-different-signer-key-that-is-long-enough-for-hs512-padding",
                Instant.now().plus(15, ChronoUnit.MINUTES));
        mockMvc.perform(get(AUDIT_ENDPOINT).header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void recordsDeniedAttemptWithActorTakenFromJwtNotFromHeader() throws Exception {
        mockMvc.perform(get(AUDIT_ENDPOINT)
                        .header("Authorization", bearer("real-user", "USER"))
                        .header("X-User-Id", "spoofed-admin"))
                .andExpect(status().isForbidden());

        List<AdminAuditLog> logs = auditLogRepository.findAll();
        assertThat(logs).hasSize(1);
        AdminAuditLog log = logs.get(0);
        assertThat(log.getAction()).isEqualTo(AdminAuditAction.ADMIN_ACCESS_DENIED);
        assertThat(log.getOutcome()).isEqualTo(AdminAuditOutcome.DENIED);
        assertThat(log.getActorUserId()).isEqualTo("real-user");
        assertThat(log.getTargetId()).isEqualTo("GET " + AUDIT_ENDPOINT);
    }

    @Test
    void recordsUnauthenticatedAttempt() throws Exception {
        mockMvc.perform(get(AUDIT_ENDPOINT)).andExpect(status().isUnauthorized());

        List<AdminAuditLog> logs = auditLogRepository.findAll();
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getActorUserId()).isNull();
        assertThat(logs.get(0).getOutcome()).isEqualTo(AdminAuditOutcome.DENIED);
    }

    @Test
    void leavesNonAdminEndpointsUntouched() throws Exception {
        // Luồng auth cũ vẫn public: không có token vẫn vào được handler (400 vì thiếu body,
        // không phải 401/403 của tầng bảo mật).
        mockMvc.perform(post("/api/v1/auth/login"))
                .andExpect(status().is4xxClientError())
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403));
    }

    private String bearer(String userId, String scope) {
        return AdminTestTokens.bearer(userId, scope);
    }

    private String token(String userId, String scope, String key, Instant expiresAt) {
        return AdminTestTokens.token(userId, scope, key, expiresAt);
    }
}
