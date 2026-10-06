package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.request.AuthenticationRequest;
import iuh.fit.identityservice.dto.response.AuthenticationResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.mapper.UserMapper;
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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ChangePasswordControllerTest {

    private static final String ENDPOINT = "/api/v1/auth/change-password";
    private static final String OLD_PASSWORD = "OldPassword123!";
    private static final String NEW_PASSWORD = "BrandNewPassword456!";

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
                .email("changer@nexushub.test")
                .password(passwordEncoder.encode(OLD_PASSWORD))
                .status(UserStatus.ACTIVE)
                .systemRole(SystemRole.USER)
                .build());
        session = authenticationService.authenticate(login(OLD_PASSWORD));
    }

    @Test
    void changesThePasswordAndEndsEverySession() throws Exception {
        change(OLD_PASSWORD, NEW_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(header().stringValues("Set-Cookie",
                        org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.containsString("access_token=;"))));

        assertThatCode(() -> authenticationService.authenticate(login(NEW_PASSWORD))).doesNotThrowAnyException();
        assertThatThrownBy(() -> authenticationService.authenticate(login(OLD_PASSWORD)))
                .isInstanceOf(AppException.class);
        // Refresh token của phiên cũ bị thu hồi, và cờ thu hồi access token được đặt.
        assertThatThrownBy(() -> authenticationService.refreshToken(session.getRefreshToken()))
                .isInstanceOf(AppException.class);
        verify(tokenRevocationService).revokeSessionsIssuedUntilNow(user.getId());
    }

    @Test
    void rejectsAWrongCurrentPassword() throws Exception {
        change("not-my-password", NEW_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(ErrorCode.PASSWORD_INCORRECT.getCode()));

        assertPasswordStillWorks(OLD_PASSWORD);
        verify(tokenRevocationService, never()).revokeSessionsIssuedUntilNow(user.getId());
    }

    @Test
    void rejectsATooShortNewPassword() throws Exception {
        change(OLD_PASSWORD, "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(ErrorCode.INVALID_PASSWORD.getCode()));

        assertPasswordStillWorks(OLD_PASSWORD);
    }

    @Test
    void rejectsABlankOrMissingNewPassword() throws Exception {
        change(OLD_PASSWORD, "")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(ErrorCode.INVALID_PASSWORD.getCode()));

        mockMvc.perform(post(ENDPOINT)
                        .header("Authorization", "Bearer " + session.getToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + OLD_PASSWORD + "\"}"))
                .andExpect(status().isBadRequest());

        assertPasswordStillWorks(OLD_PASSWORD);
    }

    @Test
    void rejectsABlankCurrentPassword() throws Exception {
        change("", NEW_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(ErrorCode.PASSWORD_INCORRECT.getCode()));

        assertPasswordStillWorks(OLD_PASSWORD);
    }

    @Test
    void rejectsReusingTheCurrentPassword() throws Exception {
        // 400, không phải 401: 401 sẽ làm frontend tưởng phiên hết hạn và tự gia hạn.
        change(OLD_PASSWORD, OLD_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(ErrorCode.PASSWORD_UNCHANGED.getCode()));

        verify(tokenRevocationService, never()).revokeSessionsIssuedUntilNow(user.getId());
    }

    @Test
    void requiresAToken() throws Exception {
        mockMvc.perform(post(ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + OLD_PASSWORD + "\",\"newPassword\":\"" + NEW_PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void userDtoExposesWhetherTheAccountIsLinkedToGoogle() {
        assertThat(UserMapper.toUserDTO(user).isGoogleLinked()).isFalse();

        user.setGoogleId("google-sub-123");
        assertThat(UserMapper.toUserDTO(user).isGoogleLinked()).isTrue();
    }

    private ResultActions change(String current, String next) throws Exception {
        return mockMvc.perform(post(ENDPOINT)
                .header("Authorization", "Bearer " + session.getToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}"));
    }

    private void assertPasswordStillWorks(String password) {
        assertThatCode(() -> authenticationService.authenticate(login(password))).doesNotThrowAnyException();
    }

    private AuthenticationRequest login(String password) {
        AuthenticationRequest request = new AuthenticationRequest();
        request.setEmail("changer@nexushub.test");
        request.setPassword(password);
        return request;
    }
}
