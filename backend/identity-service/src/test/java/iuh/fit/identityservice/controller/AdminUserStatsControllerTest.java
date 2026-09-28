package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.security.AdminTestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminUserStatsControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private UserRefreshTokenRepository refreshTokenRepository;
    @Autowired
    private AdminAuditLogRepository auditLogRepository;

    private User customer;
    private User support;
    private User superAdmin;

    @BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAll();
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
        customer = save("customer@nexushub.test", SystemRole.USER);
        support = save("support@nexushub.test", SystemRole.SUPPORT_ADMIN);
        superAdmin = save("super@nexushub.test", SystemRole.SUPER_ADMIN);
    }

    @Test
    void bothAdminRolesCanReadStats() throws Exception {
        for (User caller : new User[] {support, superAdmin}) {
            mockMvc.perform(get("/api/v1/admin/users/stats").header("Authorization", bearerFor(caller)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(3))
                    .andExpect(jsonPath("$.data.byRole.SUPER_ADMIN").value(1))
                    .andExpect(jsonPath("$.data.byStatus.ACTIVE").value(3));
        }
    }

    @Test
    void plainUserIsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users/stats").header("Authorization", bearerFor(customer)))
                .andExpect(status().isForbidden());
    }

    @Test
    void missingTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users/stats")).andExpect(status().isUnauthorized());
    }

    @Test
    void statsPathIsNotMistakenForAUserId() throws Exception {
        // /stats phải khớp endpoint thống kê, không bị hiểu là GET /{userId} với userId="stats".
        mockMvc.perform(get("/api/v1/admin/users/stats").header("Authorization", bearerFor(superAdmin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user").doesNotExist());
    }

    private User save(String email, SystemRole role) {
        return userRepository.save(User.builder().email(email).password("hashed").systemRole(role).build());
    }

    private String bearerFor(User user) {
        return AdminTestTokens.bearer(user.getId(), user.getSystemRole().name());
    }
}
