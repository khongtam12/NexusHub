package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.security.AdminTestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminUserControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private AdminAuditLogRepository auditLogRepository;

    private User target;
    private User supportAccount;
    private User superCaller;

    @BeforeEach
    void setUp() {
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
        // Authorization giờ tra DB theo userId trong token, không còn tin claim — nên
        // caller và target đều phải là bản ghi User thật, ACTIVE.
        target = userRepository.save(User.builder()
                .email("target@nexushub.test")
                .password("hashed")
                .build());
        supportAccount = userRepository.save(User.builder()
                .email("support-account@nexushub.test")
                .password("hashed")
                .systemRole(SystemRole.SUPPORT_ADMIN)
                .build());
        superCaller = userRepository.save(User.builder()
                .email("existing-super@nexushub.test")
                .password("hashed")
                .systemRole(SystemRole.SUPER_ADMIN)
                .build());
    }

    @Test
    void superAdminCanChangeRoleWithinTheOperatorGroup() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/users/{id}/system-role", supportAccount.getId())
                        .header("Authorization", bearerFor(superCaller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemRole\":\"SUPER_ADMIN\",\"reason\":\"nhận bàn giao\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.systemRole").value("SUPER_ADMIN"));

        assertThat(userRepository.findById(supportAccount.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.SUPER_ADMIN);
        assertThat(auditLogRepository.findAll()).hasSize(1);
    }

    @Test
    void refusesToPromoteACustomerAccount() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/users/{id}/system-role", target.getId())
                        .header("Authorization", bearerFor(superCaller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemRole\":\"SUPPORT_ADMIN\",\"reason\":\"tiện tay\"}"))
                .andExpect(status().is4xxClientError());

        assertThat(userRepository.findById(target.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.USER);
    }

    @Test
    void supportAdminCannotChangeSystemRole() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/users/{id}/system-role", target.getId())
                        .header("Authorization", bearerFor(supportAccount))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemRole\":\"SUPER_ADMIN\",\"reason\":\"tự nâng quyền\"}"))
                .andExpect(status().isForbidden());

        assertThat(userRepository.findById(target.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.USER);
    }

    @Test
    void plainUserCannotChangeSystemRole() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/users/{id}/system-role", target.getId())
                        .header("Authorization", bearerFor(target))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemRole\":\"SUPER_ADMIN\",\"reason\":\"thử\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void supportAdminCanListAndReadUsers() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", bearerFor(supportAccount)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3));

        mockMvc.perform(get("/api/v1/admin/users/{id}", target.getId())
                        .header("Authorization", bearerFor(supportAccount)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.email").value("target@nexushub.test"));
    }

    @Test
    void listNeverExposesPassword() throws Exception {
        String body = mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", bearerFor(superCaller)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("password").doesNotContain("hashed");
    }

    @Test
    void listSupportsSearchAndFilter() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .param("query", "existing-super")
                        .header("Authorization", bearerFor(superCaller)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));

        mockMvc.perform(get("/api/v1/admin/users")
                        .param("systemRole", "SUPER_ADMIN")
                        .header("Authorization", bearerFor(superCaller)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    void plainUserCannotListUsers() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", bearerFor(target)))
                .andExpect(status().isForbidden());
    }

    @Test
    void supportAdminCanForceLogoutButNotSuspend() throws Exception {
        mockMvc.perform(post("/api/v1/admin/users/{id}/force-logout", target.getId())
                        .header("Authorization", bearerFor(supportAccount))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"nghi ngo lo phien\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/admin/users/{id}/status", target.getId())
                        .header("Authorization", bearerFor(supportAccount))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"thu khoa\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void plainUserCannotForceLogout() throws Exception {
        mockMvc.perform(post("/api/v1/admin/users/{id}/force-logout", target.getId())
                        .header("Authorization", bearerFor(target))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"thu\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void superAdminCanSuspendUser() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/users/{id}/status", target.getId())
                        .header("Authorization", bearerFor(superCaller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"spam\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUSPENDED"));
    }

    @Test
    void rejectsRequestWithoutReason() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/users/{id}/system-role", target.getId())
                        .header("Authorization", bearerFor(superCaller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemRole\":\"SUPPORT_ADMIN\"}"))
                .andExpect(status().is4xxClientError());

        assertThat(userRepository.findById(target.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.USER);
    }

    @Test
    void suspendedCallerCanNoLongerActEvenWithAStillValidToken() throws Exception {
        // Tái hiện lỗ hổng đã vá: một SUPER_ADMIN vừa bị khoá KHÔNG được dùng access
        // token còn hạn để tiếp tục gọi API admin — kể cả để tạo tài khoản mới duy trì
        // quyền. Token của superCaller được lấy TRƯỚC khi khoá, y hệt kịch bản thật.
        String tokenTakenBeforeSuspension = bearerFor(superCaller);

        superCaller.setStatus(iuh.fit.identityservice.model.enums.UserStatus.SUSPENDED);
        userRepository.save(superCaller);

        mockMvc.perform(patch("/api/v1/admin/users/{id}/status", target.getId())
                        .header("Authorization", tokenTakenBeforeSuspension)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"pha hoai\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void downgradedCallerLosesWriteAccessImmediatelyEvenWithAStillValidToken() throws Exception {
        // Vai trò lấy từ DB, không từ claim trong token: hạ cấp có hiệu lực ngay ở lần
        // gọi kế tiếp, không phải chờ token hết hạn.
        String tokenTakenAsSuperAdmin = bearerFor(superCaller);

        superCaller.setSystemRole(SystemRole.SUPPORT_ADMIN);
        userRepository.save(superCaller);

        mockMvc.perform(patch("/api/v1/admin/users/{id}/status", target.getId())
                        .header("Authorization", tokenTakenAsSuperAdmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"spam\"}"))
                .andExpect(status().isForbidden());
    }

    private String bearerFor(User user) {
        return AdminTestTokens.bearer(user.getId(), user.getSystemRole().name());
    }
}
