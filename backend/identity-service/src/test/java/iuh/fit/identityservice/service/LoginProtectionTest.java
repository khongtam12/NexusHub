package iuh.fit.identityservice.service;

import iuh.fit.identityservice.dto.request.AuthenticationRequest;
import iuh.fit.identityservice.dto.request.ClientInfo;
import iuh.fit.identityservice.dto.request.VerifyOtpRequest;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.enums.OtpPurpose;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.repository.OtpVerificationRepository;
import iuh.fit.identityservice.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LoginProtectionTest {

    private static final String EMAIL = "user@example.test";
    private static final String IP = "10.0.0.1";
    private static final ClientInfo CLIENT = new ClientInfo("agent", IP);

    @Mock
    private UserRepository userRepository;
    @Mock
    private OtpVerificationRepository otpVerificationRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuthAttemptLimiter attemptLimiter;

    @InjectMocks
    private AuthenticationService authenticationService;

    @BeforeEach
    void setUp() {
        when(passwordEncoder.encode(anyString())).thenReturn("dummy-hash");
    }

    private AuthenticationRequest login(String password) {
        AuthenticationRequest request = new AuthenticationRequest();
        request.setEmail(EMAIL);
        request.setPassword(password);
        return request;
    }

    private VerifyOtpRequest otp() {
        VerifyOtpRequest request = new VerifyOtpRequest();
        request.setEmail(EMAIL);
        request.setOtpCode("123456");
        return request;
    }

    private void assertFailsWith(Runnable action, ErrorCode errorCode) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(AppException.class, exception ->
                        org.assertj.core.api.Assertions.assertThat(exception.getErrorCode()).isEqualTo(errorCode));
    }

    @Test
    void wrongPasswordAndUnknownEmailFailTheSameWay() {
        when(userRepository.findUserByEmail(EMAIL)).thenReturn(Optional.of(User.builder().password("real").build()));
        assertFailsWith(() -> authenticationService.authenticate(login("wrong"), CLIENT), ErrorCode.UNAUTHENTICATED);

        when(userRepository.findUserByEmail(EMAIL)).thenReturn(Optional.empty());
        assertFailsWith(() -> authenticationService.authenticate(login("wrong"), CLIENT), ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void unknownEmailStillRunsThePasswordCheck() {
        when(userRepository.findUserByEmail(EMAIL)).thenReturn(Optional.empty());

        assertFailsWith(() -> authenticationService.authenticate(login("wrong"), CLIENT), ErrorCode.UNAUTHENTICATED);

        verify(passwordEncoder).matches("wrong", "dummy-hash");
    }

    @Test
    void accountWithoutPasswordCannotLogIn() {
        when(userRepository.findUserByEmail(EMAIL)).thenReturn(Optional.of(User.builder().build()));
        when(passwordEncoder.matches(any(), eq("dummy-hash"))).thenReturn(true);

        assertFailsWith(() -> authenticationService.authenticate(login("any"), CLIENT), ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void failuresAreCountedForKnownAndUnknownEmails() {
        when(userRepository.findUserByEmail(EMAIL)).thenReturn(Optional.empty());

        assertFailsWith(() -> authenticationService.authenticate(login("wrong"), CLIENT), ErrorCode.UNAUTHENTICATED);

        verify(attemptLimiter).recordLoginFailure(EMAIL, IP);
    }

    @Test
    void blockedLoginStopsBeforeThePasswordCheck() {
        when(attemptLimiter.isLoginBlocked(EMAIL, IP)).thenReturn(true);

        assertFailsWith(() -> authenticationService.authenticate(login("right"), CLIENT), ErrorCode.TOO_MANY_ATTEMPTS);

        verify(passwordEncoder, never()).matches(any(), any());
        verify(userRepository, never()).findUserByEmail(any());
    }

    @Test
    void missingPasswordIsAnOrdinaryFailure() {
        when(userRepository.findUserByEmail(EMAIL)).thenReturn(Optional.empty());

        assertFailsWith(() -> authenticationService.authenticate(login(null), CLIENT), ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void wrongOtpIsCounted() {
        when(otpVerificationRepository.findByEmailAndOtpCodeAndIsUsedFalse(
                EMAIL, "123456", OtpPurpose.EMAIL_VERIFICATION)).thenReturn(Optional.empty());

        assertFailsWith(() -> authenticationService.verifyOtp(otp(), CLIENT), ErrorCode.INVALID_OTP);

        verify(attemptLimiter).recordOtpFailure(EMAIL);
    }

    @Test
    void blockedOtpStopsBeforeTheLookup() {
        when(attemptLimiter.isOtpBlocked(EMAIL)).thenReturn(true);

        assertFailsWith(() -> authenticationService.verifyOtp(otp(), CLIENT), ErrorCode.TOO_MANY_ATTEMPTS);

        verify(otpVerificationRepository, never()).findByEmailAndOtpCodeAndIsUsedFalse(any(), any(), any());
    }
}
