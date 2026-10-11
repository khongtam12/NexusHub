package iuh.fit.identityservice.controller;

import com.nimbusds.jwt.SignedJWT;
import iuh.fit.identityservice.dto.request.AuthenticationRequest;
import iuh.fit.identityservice.dto.request.ClientInfo;
import iuh.fit.identityservice.dto.response.AuthenticationResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.UserRefreshToken;
import iuh.fit.identityservice.model.enums.RevokeReason;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.service.AuthenticationService;
import iuh.fit.identityservice.service.SessionRevocationService;
import iuh.fit.identityservice.service.TokenRevocationService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SessionManagementTest {

    private static final String PASSWORD = "Password123!";
    private static final ClientInfo LAPTOP = new ClientInfo("Mozilla/5.0 (Windows NT 10.0) Chrome/130.0", "203.0.113.10");
    private static final ClientInfo PHONE = new ClientInfo("Mozilla/5.0 (iPhone) Safari/604.1", "198.51.100.7");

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
    @MockBean
    private SessionRevocationService sessionRevocationService;

    @BeforeEach
    void setUp() {
        cleanUp();
        saveUser("owner@nexushub.test");
        saveUser("stranger@nexushub.test");
    }

    @AfterEach
    void cleanUp() {
        refreshTokenRepository.deleteAll();
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void loginRecordsTheDeviceAndPutsTheSessionIdInTheAccessToken() throws Exception {
        AuthenticationResponse session = login("owner@nexushub.test", LAPTOP);

        UserRefreshToken row = row(session);
        assertThat(row.getSessionId()).isNotBlank();
        assertThat(row.getSessionStartedAt()).isNotNull();
        assertThat(row.getCreatedAt()).isNotNull();
        assertThat(row.getDeviceInfo()).isEqualTo(LAPTOP.userAgent());
        assertThat(row.getIpAddress()).isEqualTo(LAPTOP.ipAddress());
        assertThat(sid(session.getToken())).isEqualTo(row.getSessionId());
    }

    @Test
    void refreshKeepsTheSameSessionAndMarksTheOldTokenAsRotated() throws Exception {
        AuthenticationResponse first = login("owner@nexushub.test", LAPTOP);
        UserRefreshToken before = row(first);

        AuthenticationResponse second = authenticationService.refreshToken(first.getRefreshToken(), ClientInfo.unknown());

        UserRefreshToken rotated = refreshTokenRepository.findByJti(before.getJti()).orElseThrow();
        assertThat(rotated.getRevokeReason()).isEqualTo(RevokeReason.ROTATED);
        UserRefreshToken after = row(second);
        assertThat(after.getSessionId()).isEqualTo(before.getSessionId());
        assertThat(after.getSessionStartedAt()).isEqualTo(before.getSessionStartedAt());
        assertThat(after.getDeviceInfo()).isEqualTo(LAPTOP.userAgent());
        assertThat(sid(second.getToken())).isEqualTo(before.getSessionId());
    }

    @Test
    void listsActiveSessionsWithTheCurrentOneFirst() throws Exception {
        login("owner@nexushub.test", PHONE);
        AuthenticationResponse laptop = login("owner@nexushub.test", LAPTOP);
        login("stranger@nexushub.test", LAPTOP);

        authorized(get("/api/v1/auth/sessions"), laptop)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].current").value(true))
                .andExpect(jsonPath("$.data[0].userAgent").value(LAPTOP.userAgent()))
                .andExpect(jsonPath("$.data[1].current").value(false))
                .andExpect(jsonPath("$.data[1].ipAddress").value(PHONE.ipAddress()));
    }

    @Test
    void signingOutAnotherDeviceDoesNotSignOutTheCurrentOne() throws Exception {
        AuthenticationResponse laptop = login("owner@nexushub.test", LAPTOP);
        AuthenticationResponse phone = login("owner@nexushub.test", PHONE);
        String phoneSession = row(phone).getSessionId();

        authorized(delete("/api/v1/auth/sessions/" + phoneSession), laptop).andExpect(status().isOk());

        assertThat(refreshTokenRepository.findByJti(row(phone).getJti()).orElseThrow().getRevokeReason())
                .isEqualTo(RevokeReason.USER_REVOKED);
        verify(sessionRevocationService).revokeAll(List.of(phoneSession));

        assertThatThrownBy(() -> authenticationService.refreshToken(phone.getRefreshToken(), ClientInfo.unknown()))
                .isInstanceOf(AppException.class);
        assertThatCode(() -> authenticationService.refreshToken(laptop.getRefreshToken(), ClientInfo.unknown()))
                .doesNotThrowAnyException();
    }

    @Test
    void reusingARotatedRefreshTokenStillSignsOutEverywhere() throws Exception {
        AuthenticationResponse laptop = login("owner@nexushub.test", LAPTOP);
        AuthenticationResponse phone = login("owner@nexushub.test", PHONE);
        authenticationService.refreshToken(laptop.getRefreshToken(), ClientInfo.unknown());

        assertThatThrownBy(() -> authenticationService.refreshToken(laptop.getRefreshToken(), ClientInfo.unknown()))
                .isInstanceOf(AppException.class);

        assertThatThrownBy(() -> authenticationService.refreshToken(phone.getRefreshToken(), ClientInfo.unknown()))
                .isInstanceOf(AppException.class);
    }

    @Test
    void cannotSignOutAnotherUsersSession() throws Exception {
        AuthenticationResponse owner = login("owner@nexushub.test", LAPTOP);
        AuthenticationResponse stranger = login("stranger@nexushub.test", PHONE);

        authorized(delete("/api/v1/auth/sessions/" + row(stranger).getSessionId()), owner)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(ErrorCode.SESSION_NOT_FOUND.getCode()));

        assertThat(refreshTokenRepository.findByJti(row(stranger).getJti()).orElseThrow().getRevokedAt()).isNull();
        verify(sessionRevocationService, never()).revokeAll(anyCollection());
    }

    @Test
    void cannotRevokeTheCurrentSessionThroughThisEndpoint() throws Exception {
        AuthenticationResponse laptop = login("owner@nexushub.test", LAPTOP);

        authorized(delete("/api/v1/auth/sessions/" + row(laptop).getSessionId()), laptop)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(ErrorCode.SESSION_IS_CURRENT.getCode()));
    }

    @Test
    void signingOutOtherDevicesKeepsOnlyTheCurrentSession() throws Exception {
        AuthenticationResponse laptop = login("owner@nexushub.test", LAPTOP);
        AuthenticationResponse phone = login("owner@nexushub.test", PHONE);
        AuthenticationResponse tablet = login("owner@nexushub.test", PHONE);

        authorized(post("/api/v1/auth/sessions/revoke-others"), laptop)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.revoked").value(2));

        assertThat(refreshTokenRepository.findByJti(row(laptop).getJti()).orElseThrow().getRevokedAt()).isNull();
        assertThat(refreshTokenRepository.findByJti(row(phone).getJti()).orElseThrow().getRevokeReason())
                .isEqualTo(RevokeReason.USER_REVOKED);
        assertThat(refreshTokenRepository.findByJti(row(tablet).getJti()).orElseThrow().getRevokeReason())
                .isEqualTo(RevokeReason.USER_REVOKED);
    }

    @Test
    void logoutEndsTheSessionImmediately() throws Exception {
        AuthenticationResponse laptop = login("owner@nexushub.test", LAPTOP);
        AuthenticationResponse phone = login("owner@nexushub.test", PHONE);
        String laptopSession = row(laptop).getSessionId();

        authenticationService.logout(laptop.getRefreshToken());

        assertThat(refreshTokenRepository.findByJti(row(laptop).getJti()).orElseThrow().getRevokeReason())
                .isEqualTo(RevokeReason.LOGOUT);
        verify(sessionRevocationService).revoke(laptopSession);
        assertThatCode(() -> authenticationService.refreshToken(phone.getRefreshToken(), ClientInfo.unknown()))
                .doesNotThrowAnyException();
    }

    @Test
    void sessionEndpointsRequireAToken() throws Exception {
        mockMvc.perform(get("/api/v1/auth/sessions")).andExpect(status().isUnauthorized());
    }

    private ResultActions authorized(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
            AuthenticationResponse session) throws Exception {
        return mockMvc.perform(request
                .header("Authorization", "Bearer " + session.getToken())
                .cookie(new Cookie("refresh_token", session.getRefreshToken())));
    }

    private AuthenticationResponse login(String email, ClientInfo client) {
        AuthenticationRequest request = new AuthenticationRequest();
        request.setEmail(email);
        request.setPassword(PASSWORD);
        return authenticationService.authenticate(request, client);
    }

    private UserRefreshToken row(AuthenticationResponse session) throws Exception {
        String jti = SignedJWT.parse(session.getRefreshToken()).getJWTClaimsSet().getJWTID();
        return refreshTokenRepository.findByJti(jti).orElseThrow();
    }

    private static String sid(String accessToken) throws Exception {
        return SignedJWT.parse(accessToken).getJWTClaimsSet().getStringClaim("sid");
    }

    private void saveUser(String email) {
        userRepository.save(User.builder()
                .email(email)
                .password(passwordEncoder.encode(PASSWORD))
                .status(UserStatus.ACTIVE)
                .systemRole(SystemRole.USER)
                .build());
    }
}
