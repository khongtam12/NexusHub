package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.request.AuthenticationRequest;
import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.security.AdminTestTokens;
import iuh.fit.identityservice.service.AuthenticationService;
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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminAccountControllerTest {

    private static final String ENDPOINT = "/api/v1/admin/accounts";
    private static final String NEW_ADMIN_PASSWORD = "NewOperator123!";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private AdminAuditLogRepository auditLogRepository;
    @Autowired
    private UserRefreshTokenRepository refreshTokenRepository;
    @Autowired
    private AuthenticationService authenticationService;

    private User superCaller;
    private User supportCaller;
    private User plainUserCaller;

    @BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAll();
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
        // Authorization tra DB theo userId trong token, nên caller phải là User thật.
        superCaller = userRepository.save(User.builder()
                .email("caller-super@nexushub.test")
                .password("hashed")
                .status(UserStatus.ACTIVE)
                .systemRole(SystemRole.SUPER_ADMIN)
                .build());
        supportCaller = userRepository.save(User.builder()
                .email("caller-support@nexushub.test")
                .password("hashed")
                .status(UserStatus.ACTIVE)
                .systemRole(SystemRole.SUPPORT_ADMIN)
                .build());
        plainUserCaller = userRepository.save(User.builder()
                .email("caller-user@nexushub.test")
                .password("hashed")
                .status(UserStatus.ACTIVE)
                .build());
    }

    @Test
    void superAdminCreatesAnOperatorAccountThatCanLogIn() throws Exception {
        mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", bearerFor(superCaller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("ops1@nexushub.test", NEW_ADMIN_PASSWORD, "SUPPORT_ADMIN")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.systemRole").value("SUPPORT_ADMIN"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        User created = userRepository.findUserByEmail("ops1@nexushub.test").orElseThrow();
        assertThat(created.getSystemRole()).isEqualTo(SystemRole.SUPPORT_ADMIN);
        assertThat(created.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(created.getLastActiveTenantId()).isNull();

        AuthenticationRequest login = new AuthenticationRequest();
        login.setEmail("ops1@nexushub.test");
        login.setPassword(NEW_ADMIN_PASSWORD);
        assertThatCode(() -> authenticationService.authenticate(login)).doesNotThrowAnyException();
    }

    @Test
    void refusesWhenEmailBelongsToAnExistingCustomer() throws Exception {
        User customer = userRepository.save(User.builder()
                .email("customer@nexushub.test")
                .password("customer-hash")
                .status(UserStatus.ACTIVE)
                .build());

        mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", bearerFor(superCaller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("customer@nexushub.test", NEW_ADMIN_PASSWORD, "SUPER_ADMIN")))
                .andExpect(status().is4xxClientError());

        User unchanged = userRepository.findById(customer.getId()).orElseThrow();
        assertThat(unchanged.getSystemRole()).isEqualTo(SystemRole.USER);
        assertThat(unchanged.getPassword()).isEqualTo("customer-hash");
    }

    @Test
    void refusesToCreateAccountWithCustomerRole() throws Exception {
        mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", bearerFor(superCaller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("ops2@nexushub.test", NEW_ADMIN_PASSWORD, "USER")))
                .andExpect(status().is4xxClientError());

        assertThat(userRepository.findUserByEmail("ops2@nexushub.test")).isEmpty();
    }

    @Test
    void refusesShortPassword() throws Exception {
        mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", bearerFor(superCaller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("ops3@nexushub.test", "short", "SUPPORT_ADMIN")))
                .andExpect(status().is4xxClientError());

        assertThat(userRepository.findUserByEmail("ops3@nexushub.test")).isEmpty();
    }

    @Test
    void supportAdminCannotCreateAccounts() throws Exception {
        mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", bearerFor(supportCaller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("ops4@nexushub.test", NEW_ADMIN_PASSWORD, "SUPER_ADMIN")))
                .andExpect(status().isForbidden());

        assertThat(userRepository.findUserByEmail("ops4@nexushub.test")).isEmpty();
    }

    @Test
    void plainUserCannotCreateAccounts() throws Exception {
        mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", bearerFor(plainUserCaller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("ops5@nexushub.test", NEW_ADMIN_PASSWORD, "SUPER_ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    void auditRecordsCreationWithoutLeakingThePassword() throws Exception {
        mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", bearerFor(superCaller))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("ops6@nexushub.test", NEW_ADMIN_PASSWORD, "SUPPORT_ADMIN")))
                .andExpect(status().isCreated());

        List<AdminAuditLog> logs = auditLogRepository.findAll();
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getAction()).isEqualTo(AdminAuditAction.CREATE_ADMIN_ACCOUNT);
        assertThat(logs.get(0).getValueAfter()).isEqualTo("SUPPORT_ADMIN");
        assertThat(logs.get(0).toString()).doesNotContain(NEW_ADMIN_PASSWORD);
        assertThat(logs.get(0).getReason()).isEqualTo("mo rong doi van hanh");
    }

    private String body(String email, String password, String role) {
        return """
                {"email":"%s","password":"%s","firstName":"Ops","lastName":"Member",\
                "systemRole":"%s","reason":"mo rong doi van hanh"}"""
                .formatted(email, password, role);
    }

    private String bearerFor(User user) {
        return AdminTestTokens.bearer(user.getId(), user.getSystemRole().name());
    }
}
