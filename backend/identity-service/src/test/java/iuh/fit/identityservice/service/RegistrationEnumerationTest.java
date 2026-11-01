package iuh.fit.identityservice.service;

import iuh.fit.identityservice.client.MembershipClient;
import iuh.fit.identityservice.client.WorkSpaceClient;
import iuh.fit.identityservice.dto.response.UserDTO;
import iuh.fit.identityservice.dto.request.RegisterRequest;
import iuh.fit.identityservice.dto.request.ResendOtpRequest;
import iuh.fit.identityservice.model.OtpVerification;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.OtpPurpose;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.OtpVerificationRepository;
import iuh.fit.identityservice.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RegistrationEnumerationTest {

    private static final String EMAIL = "user@example.test";

    @Mock
    private UserRepository userRepository;
    @Mock
    private OtpVerificationRepository otpVerificationRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private RabbitTemplate rabbitTemplate;
    @Mock
    private WorkSpaceClient workSpaceClient;
    @Mock
    private MembershipClient membershipClient;

    @InjectMocks
    private AuthenticationService authenticationService;

    @BeforeEach
    void setUp() {
        when(otpVerificationRepository.findUnusedByPurposeNewestFirst(EMAIL, OtpPurpose.EMAIL_VERIFICATION))
                .thenReturn(List.of());
    }

    private void existingUser(UserStatus status) {
        User user = User.builder().id("real-id").email(EMAIL).status(status).lastActiveTenantId("real-tenant").build();
        when(userRepository.findUserByEmail(EMAIL)).thenReturn(Optional.of(user));
    }

    private void otpIssuedSecondsAgo(long seconds) {
        OtpVerification otp = OtpVerification.builder()
                .createdAt(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(seconds))
                .build();
        when(otpVerificationRepository.findUnusedByPurposeNewestFirst(EMAIL, OtpPurpose.EMAIL_VERIFICATION))
                .thenReturn(List.of(otp));
    }

    private RegisterRequest register() {
        RegisterRequest request = new RegisterRequest();
        request.setEmail(EMAIL);
        request.setPassword("Password-1");
        request.setFirstName("New");
        request.setLastName("Person");
        return request;
    }

    private ResendOtpRequest resend() {
        ResendOtpRequest request = new ResendOtpRequest();
        request.setEmail(EMAIL);
        return request;
    }

    private void verifyNoOtpSent() {
        verify(otpVerificationRepository, never()).save(any());
        verify(rabbitTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, names = {"ACTIVE", "SUSPENDED"})
    void registeringAnExistingEmailLooksLikeSuccessAndChangesNothing(UserStatus status) {
        existingUser(status);

        UserDTO response = authenticationService.register(register());

        assertThat(response.getEmail()).isEqualTo(EMAIL);
        assertThat(response.getStatus()).isEqualTo(UserStatus.PENDING_VERIFICATION);
        assertThat(response.getId()).isNotBlank().isNotEqualTo("real-id");
        assertThat(response.getLastActiveTenantId()).isNotBlank().isNotEqualTo("real-tenant");
        verify(userRepository, never()).saveAndFlush(any());
        verify(userRepository, never()).save(any());
        verifyNoInteractions(workSpaceClient, membershipClient);
        verifyNoOtpSent();
    }

    @Test
    void registeringAnExistingEmailStillHashesThePassword() {
        existingUser(UserStatus.ACTIVE);

        authenticationService.register(register());

        verify(passwordEncoder).encode("Password-1");
    }

    @Test
    void registeringAgainWhilePendingResendsTheCode() {
        existingUser(UserStatus.PENDING_VERIFICATION);

        authenticationService.register(register());

        verify(otpVerificationRepository).save(any());
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void registeringAgainWhilePendingRespectsTheCooldown() {
        existingUser(UserStatus.PENDING_VERIFICATION);
        otpIssuedSecondsAgo(10);

        authenticationService.register(register());

        verifyNoOtpSent();
    }

    @Test
    void resendForUnknownEmailSucceedsSilently() {
        when(userRepository.findUserByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatCode(() -> authenticationService.resendOtp(resend())).doesNotThrowAnyException();

        verifyNoOtpSent();
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, names = {"ACTIVE", "SUSPENDED"})
    void resendForVerifiedOrSuspendedAccountSucceedsSilently(UserStatus status) {
        existingUser(status);

        assertThatCode(() -> authenticationService.resendOtp(resend())).doesNotThrowAnyException();

        verifyNoOtpSent();
    }

    @Test
    void resendWithinCooldownSendsNothing() {
        existingUser(UserStatus.PENDING_VERIFICATION);
        otpIssuedSecondsAgo(59);

        authenticationService.resendOtp(resend());

        verifyNoOtpSent();
    }

    @Test
    void resendAfterCooldownSendsANewCode() {
        existingUser(UserStatus.PENDING_VERIFICATION);
        otpIssuedSecondsAgo(61);

        authenticationService.resendOtp(resend());

        verify(otpVerificationRepository).save(any());
    }

    @Test
    void firstResendWithoutAnyActiveCodeSendsANewCode() {
        existingUser(UserStatus.PENDING_VERIFICATION);

        authenticationService.resendOtp(resend());

        verify(otpVerificationRepository).save(any());
    }
}
