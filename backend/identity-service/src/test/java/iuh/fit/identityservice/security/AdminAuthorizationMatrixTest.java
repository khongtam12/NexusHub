package iuh.fit.identityservice.security;

import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.repository.UserRepository;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Authorization của nhánh admin tra DB theo userId trong token (xem
 * AdminAuthenticationFilter) — không tin claim scope trong token, vì token cũ vẫn sống
 * tới 15 phút sau khi tài khoản bị khoá hoặc hạ cấp. Điều này đã được xác nhận là một
 * lỗ hổng thật bằng hệ thống chạy thật trước khi vá: một SUPER_ADMIN vừa bị khoá vẫn dùng
 * token cũ tạo được tài khoản SUPER_ADMIN mới để duy trì quyền.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminAuthorizationMatrixTest {

    private static final String SIGNER_KEY = AdminTestTokens.SIGNER_KEY;
    private static final String AUDIT_ENDPOINT = "/api/v1/admin/audit-logs";
    private static final String USERS_ENDPOINT = "/api/v1/admin/users";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AdminAuditLogRepository auditLogRepository;
    @Autowired
    private UserRepository userRepository;

    private User plainUser;
    private User supportAdmin;
    private User superAdmin;

    @BeforeEach
    void setUp() {
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
        plainUser = save("user@nexushub.test", SystemRole.USER, UserStatus.ACTIVE);
        supportAdmin = save("support@nexushub.test", SystemRole.SUPPORT_ADMIN, UserStatus.ACTIVE);
        superAdmin = save("super@nexushub.test", SystemRole.SUPER_ADMIN, UserStatus.ACTIVE);
    }

    @Test
    void rejectsRequestWithoutToken() throws Exception {
        mockMvc.perform(get(AUDIT_ENDPOINT))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsPlainUser() throws Exception {
        mockMvc.perform(get(AUDIT_ENDPOINT).header("Authorization", bearer(plainUser)))
                .andExpect(status().isForbidden());
    }

    @Test
    void allowsSupportAdminToReadSharedEndpointsButDeniesAuditLogs() throws Exception {
        mockMvc.perform(get(USERS_ENDPOINT).header("Authorization", bearer(supportAdmin)))
                .andExpect(status().isOk());
        mockMvc.perform(get(AUDIT_ENDPOINT).header("Authorization", bearer(supportAdmin)))
                .andExpect(status().isForbidden());
    }

    @Test
    void allowsSuperAdminToRead() throws Exception {
        mockMvc.perform(get(AUDIT_ENDPOINT).header("Authorization", bearer(superAdmin)))
                .andExpect(status().isOk());
    }

    @Test
    void deniesWriteForSupportAdminButNotForSuperAdmin() throws Exception {
        mockMvc.perform(post(AUDIT_ENDPOINT).header("Authorization", bearer(supportAdmin)))
                .andExpect(status().isForbidden());

        // SUPER_ADMIN qua được tầng phân quyền; 405 chứng tỏ request đã tới tầng routing.
        mockMvc.perform(post(AUDIT_ENDPOINT).header("Authorization", bearer(superAdmin)))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", "GET"))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void rejectsExpiredToken() throws Exception {
        String expired = AdminTestTokens.token(superAdmin.getId(), "SUPER_ADMIN", SIGNER_KEY,
                Instant.now().minus(1, ChronoUnit.MINUTES));
        mockMvc.perform(get(AUDIT_ENDPOINT).header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() throws Exception {
        String forged = AdminTestTokens.token(superAdmin.getId(), "SUPER_ADMIN",
                "a-completely-different-signer-key-that-is-long-enough-for-hs512-padding",
                Instant.now().plus(15, ChronoUnit.MINUTES));
        mockMvc.perform(get(AUDIT_ENDPOINT).header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsTokenForAUserThatNoLongerExists() throws Exception {
        // Token có chữ ký hợp lệ và chưa hết hạn, nhưng userId không khớp bản ghi nào
        // (tài khoản đã bị xoá) — phải bị chặn giống hệt token vô hiệu, không được tin
        // theo claim trong token.
        String tokenForDeletedUser = AdminTestTokens.bearer("khong-ton-tai", "SUPER_ADMIN");
        mockMvc.perform(get(AUDIT_ENDPOINT).header("Authorization", tokenForDeletedUser))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void suspendedAdminTokenTakenBeforeSuspensionNoLongerWorks() throws Exception {
        // Đây là kịch bản đã xác nhận là lỗ hổng thật trên hệ thống chạy thật: lấy token
        // TRƯỚC khi khoá, rồi khoá tài khoản, token cũ (còn hạn) phải mất tác dụng ngay
        // ở lần gọi kế tiếp — không được chờ tới khi access token tự hết hạn.
        String tokenTakenBeforeSuspension = bearer(superAdmin);

        superAdmin.setStatus(UserStatus.SUSPENDED);
        userRepository.save(superAdmin);

        mockMvc.perform(get(AUDIT_ENDPOINT).header("Authorization", tokenTakenBeforeSuspension))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void downgradedAdminTokenReflectsNewRoleImmediately() throws Exception {
        String tokenTakenAsSuperAdmin = bearer(superAdmin);

        superAdmin.setSystemRole(SystemRole.SUPPORT_ADMIN);
        userRepository.save(superAdmin);

        // Đọc các trang hỗ trợ vẫn được (SUPPORT_ADMIN đọc được), nhưng audit-logs và thao tác ghi
        // thì bị chặn ngay dù token cũ vẫn mang chữ ký hợp lệ và ghi ngày hết hạn xa.
        mockMvc.perform(get(USERS_ENDPOINT).header("Authorization", tokenTakenAsSuperAdmin))
                .andExpect(status().isOk());
        mockMvc.perform(get(AUDIT_ENDPOINT).header("Authorization", tokenTakenAsSuperAdmin))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(AUDIT_ENDPOINT).header("Authorization", tokenTakenAsSuperAdmin))
                .andExpect(status().isForbidden());
    }

    @Test
    void recordsDeniedAttemptWithActorTakenFromJwtNotFromHeader() throws Exception {
        mockMvc.perform(get(AUDIT_ENDPOINT)
                        .header("Authorization", bearer(plainUser))
                        .header("X-User-Id", "spoofed-admin"))
                .andExpect(status().isForbidden());

        List<AdminAuditLog> logs = auditLogRepository.findAll();
        assertThat(logs).hasSize(1);
        AdminAuditLog log = logs.get(0);
        assertThat(log.getAction()).isEqualTo(AdminAuditAction.ADMIN_ACCESS_DENIED);
        assertThat(log.getOutcome()).isEqualTo(AdminAuditOutcome.DENIED);
        assertThat(log.getActorUserId()).isEqualTo(plainUser.getId());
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
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void missingRequiredQueryParameterReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/auth/user"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    private User save(String email, SystemRole role, UserStatus status) {
        return userRepository.save(User.builder()
                .email(email)
                .password("hashed")
                .systemRole(role)
                .status(status)
                .build());
    }

    private String bearer(User user) {
        return AdminTestTokens.bearer(user.getId(), user.getSystemRole().name());
    }
}
