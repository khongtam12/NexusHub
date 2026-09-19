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

    @BeforeEach
    void setUp() {
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
        target = userRepository.save(User.builder()
                .email("target@nexushub.test")
                .password("hashed")
                .build());
        userRepository.save(User.builder()
                .email("existing-super@nexushub.test")
                .password("hashed")
                .systemRole(SystemRole.SUPER_ADMIN)
                .build());
    }

    @Test
    void superAdminCanChangeSystemRole() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/users/{id}/system-role", target.getId())
                        .header("Authorization", AdminTestTokens.bearer("super-1", "SUPER_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemRole\":\"SUPPORT_ADMIN\",\"reason\":\"vào ca trực\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.systemRole").value("SUPPORT_ADMIN"));

        assertThat(userRepository.findById(target.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.SUPPORT_ADMIN);
        assertThat(auditLogRepository.findAll()).hasSize(1);
    }

    @Test
    void supportAdminCannotChangeSystemRole() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/users/{id}/system-role", target.getId())
                        .header("Authorization", AdminTestTokens.bearer("support-1", "SUPPORT_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemRole\":\"SUPER_ADMIN\",\"reason\":\"tự nâng quyền\"}"))
                .andExpect(status().isForbidden());

        assertThat(userRepository.findById(target.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.USER);
    }

    @Test
    void plainUserCannotChangeSystemRole() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/users/{id}/system-role", target.getId())
                        .header("Authorization", AdminTestTokens.bearer("user-1", "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemRole\":\"SUPER_ADMIN\",\"reason\":\"thử\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void supportAdminCanListAndReadUsers() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", AdminTestTokens.bearer("support-1", "SUPPORT_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2));

        mockMvc.perform(get("/api/v1/admin/users/{id}", target.getId())
                        .header("Authorization", AdminTestTokens.bearer("support-1", "SUPPORT_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.email").value("target@nexushub.test"));
    }

    @Test
    void listNeverExposesPassword() throws Exception {
        String body = mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", AdminTestTokens.bearer("super-1", "SUPER_ADMIN")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("password").doesNotContain("hashed");
    }

    @Test
    void listSupportsSearchAndFilter() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .param("query", "existing-super")
                        .header("Authorization", AdminTestTokens.bearer("super-1", "SUPER_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));

        mockMvc.perform(get("/api/v1/admin/users")
                        .param("systemRole", "SUPER_ADMIN")
                        .header("Authorization", AdminTestTokens.bearer("super-1", "SUPER_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    void plainUserCannotListUsers() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", AdminTestTokens.bearer("user-1", "USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void supportAdminCanForceLogoutButNotSuspend() throws Exception {
        mockMvc.perform(post("/api/v1/admin/users/{id}/force-logout", target.getId())
                        .header("Authorization", AdminTestTokens.bearer("support-1", "SUPPORT_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"nghi ngo lo phien\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/admin/users/{id}/status", target.getId())
                        .header("Authorization", AdminTestTokens.bearer("support-1", "SUPPORT_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"thu khoa\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void plainUserCannotForceLogout() throws Exception {
        mockMvc.perform(post("/api/v1/admin/users/{id}/force-logout", target.getId())
                        .header("Authorization", AdminTestTokens.bearer("user-1", "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"thu\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void superAdminCanSuspendUser() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/users/{id}/status", target.getId())
                        .header("Authorization", AdminTestTokens.bearer("super-1", "SUPER_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"spam\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUSPENDED"));
    }

    @Test
    void rejectsRequestWithoutReason() throws Exception {
        mockMvc.perform(patch("/api/v1/admin/users/{id}/system-role", target.getId())
                        .header("Authorization", AdminTestTokens.bearer("super-1", "SUPER_ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemRole\":\"SUPPORT_ADMIN\"}"))
                .andExpect(status().is4xxClientError());

        assertThat(userRepository.findById(target.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.USER);
    }
}
