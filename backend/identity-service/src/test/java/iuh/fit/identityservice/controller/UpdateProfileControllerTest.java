package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.request.AuthenticationRequest;
import iuh.fit.identityservice.dto.response.AuthenticationResponse;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.service.AuthenticationService;
import iuh.fit.identityservice.service.TokenRevocationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UpdateProfileControllerTest {

    private static final String ENDPOINT = "/api/v1/auth/me";
    private static final String EMAIL = "profile@nexushub.test";
    private static final String PASSWORD = "Password123!";
    private static final String OLD_AVATAR = "https://cdn.nexushub.test/old.png";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AuthenticationService authenticationService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private UserRefreshTokenRepository refreshTokenRepository;
    @Autowired
    private AdminAuditLogRepository auditLogRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockBean
    private TokenRevocationService tokenRevocationService;

    private User user;
    private AuthenticationResponse session;

    @AfterEach
    void cleanUp() {
        refreshTokenRepository.deleteAll();
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
    }

    @BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAll();
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
        user = userRepository.save(User.builder()
                .email(EMAIL)
                .password(passwordEncoder.encode(PASSWORD))
                .firstName("Old")
                .lastName("Name")
                .avatarUrl(OLD_AVATAR)
                .status(UserStatus.ACTIVE)
                .systemRole(SystemRole.USER)
                .build());
        AuthenticationRequest login = new AuthenticationRequest();
        login.setEmail(EMAIL);
        login.setPassword(PASSWORD);
        session = authenticationService.authenticate(login);
    }

    @Test
    void updatesNamesAndAvatarAndReturnsTheProfile() throws Exception {
        update("{\"firstName\":\"  Trung \",\"lastName\":\" Mai \",\"avatarUrl\":\"https://cdn.nexushub.test/new.png\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.firstName").value("Trung"))
                .andExpect(jsonPath("$.data.lastName").value("Mai"))
                .andExpect(jsonPath("$.data.avatarUrl").value("https://cdn.nexushub.test/new.png"))
                .andExpect(jsonPath("$.data.email").value(EMAIL));

        User saved = reload();
        assertThat(saved.getFirstName()).isEqualTo("Trung");
        assertThat(saved.getLastName()).isEqualTo("Mai");
        assertThat(saved.getAvatarUrl()).isEqualTo("https://cdn.nexushub.test/new.png");
    }

    @Test
    void blankLastNameAndAvatarAreCleared() throws Exception {
        update("{\"firstName\":\"Trung\",\"lastName\":\"  \",\"avatarUrl\":\"\"}")
                .andExpect(status().isOk());

        User saved = reload();
        assertThat(saved.getLastName()).isNull();
        assertThat(saved.getAvatarUrl()).isNull();
    }

    @Test
    void emailAndPasswordCannotBeChangedThroughThisEndpoint() throws Exception {
        update("{\"firstName\":\"Trung\",\"email\":\"hijack@nexushub.test\",\"password\":\"x\"}")
                .andExpect(status().isOk());

        User saved = reload();
        assertThat(saved.getEmail()).isEqualTo(EMAIL);
        assertThat(passwordEncoder.matches(PASSWORD, saved.getPassword())).isTrue();
    }

    @Test
    void rejectsABlankFirstName() throws Exception {
        update("{\"firstName\":\"   \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(ErrorCode.PROFILE_FIRST_NAME_INVALID.getCode()));

        assertThat(reload().getFirstName()).isEqualTo("Old");
    }

    @Test
    void rejectsATooLongLastName() throws Exception {
        update("{\"firstName\":\"Trung\",\"lastName\":\"" + "x".repeat(121) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(ErrorCode.PROFILE_LAST_NAME_INVALID.getCode()));
    }

    @Test
    void rejectsANonHttpAvatarUrl() throws Exception {
        for (String url : new String[]{"javascript:alert(1)", "ftp://x/y.png", "https://has space.png"}) {
            update("{\"firstName\":\"Trung\",\"avatarUrl\":\"" + url + "\"}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(ErrorCode.PROFILE_AVATAR_URL_INVALID.getCode()));
        }

        assertThat(reload().getAvatarUrl()).isEqualTo(OLD_AVATAR);
    }

    @Test
    void requiresAToken() throws Exception {
        mockMvc.perform(patch(ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Trung\"}"))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions update(String body) throws Exception {
        return mockMvc.perform(patch(ENDPOINT)
                .header("Authorization", "Bearer " + session.getToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private User reload() {
        return userRepository.findById(user.getId()).orElseThrow();
    }
}
