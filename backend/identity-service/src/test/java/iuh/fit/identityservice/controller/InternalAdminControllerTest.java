package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Nhánh nội bộ dùng bởi workspace-service. Secret khớp application-test.properties
 * (internal.admin.shared-secret).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InternalAdminControllerTest {

    private static final String VALID_SECRET = "test-internal-admin-shared-secret";
    private static final String SECRET_HEADER = "X-Internal-Secret";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private AdminAuditLogRepository auditLogRepository;

    private User activeUser;
    private User suspendedUser;

    @BeforeEach
    void setUp() {
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
        activeUser = userRepository.save(User.builder()
                .email("active-actor@nexushub.test")
                .password("hashed")
                .systemRole(SystemRole.SUPER_ADMIN)
                .build());
        suspendedUser = userRepository.save(User.builder()
                .email("suspended-actor@nexushub.test")
                .password("hashed")
                .systemRole(SystemRole.SUPER_ADMIN)
                .status(UserStatus.SUSPENDED)
                .build());
    }

    @Test
    void returnsActorForActiveUserWithValidSecret() throws Exception {
        mockMvc.perform(get("/internal/admin/actors/{userId}", activeUser.getId())
                        .header(SECRET_HEADER, VALID_SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(activeUser.getId()))
                .andExpect(jsonPath("$.data.email").value("active-actor@nexushub.test"))
                .andExpect(jsonPath("$.data.systemRole").value("SUPER_ADMIN"));
    }

    @Test
    void returnsNotFoundForSuspendedUser() throws Exception {
        // Actor phải được tra lại từ DB mỗi lần, không tin claim cũ trong JWT — token của
        // một actor vừa bị khoá không còn hợp lệ dù chữ ký/hạn còn đúng.
        mockMvc.perform(get("/internal/admin/actors/{userId}", suspendedUser.getId())
                        .header(SECRET_HEADER, VALID_SECRET))
                .andExpect(status().isNotFound());
    }

    @Test
    void returnsNotFoundForUnknownUser() throws Exception {
        mockMvc.perform(get("/internal/admin/actors/{userId}", "does-not-exist")
                        .header(SECRET_HEADER, VALID_SECRET))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsGetActorWithoutValidSecret() throws Exception {
        mockMvc.perform(get("/internal/admin/actors/{userId}", activeUser.getId()))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/internal/admin/actors/{userId}", activeUser.getId())
                        .header(SECRET_HEADER, "wrong-secret"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void recordsAuditLogWithNewTenantActionsAndKeepsExplicitIpAndUserAgent() throws Exception {
        String body = """
                {
                  "actorUserId": "%s",
                  "actorEmail": "active-actor@nexushub.test",
                  "actorRole": "SUPER_ADMIN",
                  "action": "SUSPEND_TENANT",
                  "targetType": "TENANT",
                  "targetId": "tenant-123",
                  "reason": "vi pham dieu khoan",
                  "outcome": "SUCCESS",
                  "ipAddress": "203.0.113.9",
                  "userAgent": "OriginalBrowserUA/1.0"
                }
                """.formatted(activeUser.getId());

        mockMvc.perform(post("/internal/admin/audit-logs")
                        .header(SECRET_HEADER, VALID_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        List<AdminAuditLog> logs = auditLogRepository.findAll();
        assertThat(logs).hasSize(1);
        AdminAuditLog saved = logs.get(0);
        assertThat(saved.getActorUserId()).isEqualTo(activeUser.getId());
        assertThat(saved.getAction().name()).isEqualTo("SUSPEND_TENANT");
        assertThat(saved.getTargetId()).isEqualTo("tenant-123");
        // ip/userAgent phải giữ nguyên giá trị workspace-service gửi lên (của trình duyệt
        // gốc), không bị AdminAuditService.record ghi đè bằng thông tin của chính lời gọi
        // Feign nội bộ.
        assertThat(saved.getIpAddress()).isEqualTo("203.0.113.9");
        assertThat(saved.getUserAgent()).isEqualTo("OriginalBrowserUA/1.0");
    }

    @Test
    void rejectsAuditLogWriteWithoutValidSecret() throws Exception {
        String body = """
                {
                  "actorUserId": "%s",
                  "actorEmail": "active-actor@nexushub.test",
                  "actorRole": "SUPER_ADMIN",
                  "action": "SUSPEND_TENANT",
                  "targetType": "TENANT",
                  "targetId": "tenant-123",
                  "outcome": "SUCCESS"
                }
                """.formatted(activeUser.getId());

        mockMvc.perform(post("/internal/admin/audit-logs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized());

        assertThat(auditLogRepository.findAll()).isEmpty();
    }
}
