package iuh.fit.identityservice.service;

import iuh.fit.identityservice.util.EmailNormalizer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import iuh.fit.identityservice.client.MembershipClient;
import iuh.fit.identityservice.client.WorkSpaceClient;
import iuh.fit.identityservice.dto.event.SendOtpEvent;
import iuh.fit.identityservice.dto.request.*;
import iuh.fit.identityservice.dto.response.AuthenticationResponse;
import iuh.fit.identityservice.dto.response.TenantResponse;
import iuh.fit.identityservice.dto.response.UserDTO;
import iuh.fit.identityservice.dto.response.WorkspaceConfigDto;
import iuh.fit.identityservice.mapper.UserMapper;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.OtpVerification;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.UserRefreshToken;
import iuh.fit.identityservice.model.enums.OtpPurpose;
import iuh.fit.identityservice.model.enums.RevokeReason;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.OtpVerificationRepository;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import iuh.fit.identityservice.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.experimental.NonFinal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthenticationService {

    private final UserRepository userRepository;
    private final UserRefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final MembershipClient membershipClient;
    private final WorkSpaceClient workSpaceClient;
    private final OtpVerificationRepository otpVerificationRepository;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;
    private final GoogleIdTokenVerifier googleIdTokenVerifier;
    private final TokenRevocationService tokenRevocationService;
    private final SessionRevocationService sessionRevocationService;
    private final AuthAttemptLimiter attemptLimiter;
    private volatile String dummyPasswordHash;
    @NonFinal
    @Value("${jwt.signer-key}")
    protected String JWT_SIGNER_KEY;

    private static final long ACCESS_TOKEN_MINUTES = 15;
    private static final long REFRESH_TOKEN_DAYS = 7;
    private static final Duration OTP_RESEND_COOLDOWN = Duration.ofSeconds(60);


    public AuthenticationResponse authenticate(AuthenticationRequest request) {
        return authenticate(request, ClientInfo.unknown());
    }

    public AuthenticationResponse authenticate(AuthenticationRequest request, ClientInfo client) {
        if (attemptLimiter.isLoginBlocked(request.getEmail(), client.ipAddress())) {
            throw new AppException(ErrorCode.TOO_MANY_ATTEMPTS);
        }

        Optional<User> found = userRepository.findUserByEmail(request.getEmail());
        String storedHash = found.map(User::getPassword).orElse(null);
        String rawPassword = request.getPassword() != null ? request.getPassword() : "";
        boolean matches = passwordEncoder.matches(rawPassword, storedHash != null ? storedHash : dummyPasswordHash());
        if (storedHash == null || !matches) {
            attemptLimiter.recordLoginFailure(request.getEmail(), client.ipAddress());
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }

        User user = found.get();
        attemptLimiter.clearLoginFailures(request.getEmail());

        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new AppException(ErrorCode.ACCOUNT_SUSPENDED);
        }

        String sessionId = UUID.randomUUID().toString();
        String accessToken = generateToken(user, ACCESS_TOKEN_MINUTES, ChronoUnit.MINUTES, sessionId);
        String refreshToken = generateRefreshTokenAndSave(
                user, sessionId, LocalDateTime.now(ZoneOffset.UTC), client);

        return AuthenticationResponse.builder()
                .userId(user.getId())
                .token(accessToken)
                .refreshToken(refreshToken)
                .authenticated(true)
                .build();
    }

    private String dummyPasswordHash() {
        if (dummyPasswordHash == null) {
            dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
        }
        return dummyPasswordHash;
    }

    @Transactional
    public UserDTO register(RegisterRequest request) {
        Optional<User> existing = userRepository.findUserByEmail(request.getEmail());
        if (existing.isPresent()) {
            return respondToDuplicateRegistration(existing.get(), request);
        }

        User user = User.builder()
                .email(EmailNormalizer.normalize(request.getEmail()))
                .password(passwordEncoder.encode(request.getPassword()))
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .status(UserStatus.PENDING_VERIFICATION)
                .build();

        user = userRepository.saveAndFlush(user);

        TenantResponse tenant = createDefaultWorkspaceFor(user, request.getCompanyName(),
                request.getCompanySizeBand(), request.getExpectedAgents(), request.getMaxAgents());
        user.setLastActiveTenantId(tenant.getId());
        userRepository.save(user);

        // Sinh mã OTP và gửi email xác thực qua RabbitMQ
        generateAndSendOtp(user.getEmail(), user.getFirstName());

        return UserMapper.toUserDTO(user);
    }

    /**
     * Tạo workspace + gán user làm thành viên, dùng cho đăng ký thủ công (register) —
     * nơi form đã thu thập companyName/companySize trước khi gọi API. Đăng ký qua Google
     * không thu thập được thông tin này nên KHÔNG gọi method này (xem authenticateWithGoogle).
     */
    private TenantResponse createDefaultWorkspaceFor(User user, String companyName, String companySizeBand,
            Integer expectedAgents, Integer legacyMaxAgents) {
        String tenantName = (companyName != null && !companyName.isBlank())
                ? companyName
                : (user.getFirstName() + " " + user.getLastName()).trim() + "'s Workspace";

        TenantDTO dto = TenantDTO.builder()
                .creatorUserId(user.getId())
                .name(tenantName)
                .companySizeBand(companySizeBand)
                .expectedAgents(expectedAgents != null ? expectedAgents : legacyMaxAgents)
                .build();
        TenantResponse tenant = workSpaceClient.createTenant(dto).getData();
        try {
            CreateTenantMemberRequest rq = CreateTenantMemberRequest.builder()
                    .userId(user.getId())
                    .tenantId(tenant.getId())
                    .joinedAt(LocalDateTime.now())
                    .build();
            membershipClient.create(rq);
        } catch (Exception e) {
            log.warn(
                    "Notice: Member creation call in identity-service (already created by workspace-service or handled): {}",
                    e.getMessage());
        }
        return tenant;
    }

    /**
     * Đăng nhập/đăng ký bằng Google ID token (Google Identity Services, xác thực phía client).
     * Không đổi shape của AuthenticationResponse — dùng chung generateToken/generateRefreshTokenAndSave
     * với luồng đăng nhập thường để CookieUtil/FE xử lý y hệt nhau.
     */
    @Transactional
    public AuthenticationResponse authenticateWithGoogle(GoogleLoginRequest request) {
        return authenticateWithGoogle(request, ClientInfo.unknown());
    }

    @Transactional
    public AuthenticationResponse authenticateWithGoogle(GoogleLoginRequest request, ClientInfo client) {
        GoogleIdToken idToken;
        try {
            idToken = googleIdTokenVerifier.verify(request.getIdToken());
        } catch (Exception e) {
            log.warn("Google ID token verify error: {}", e.getMessage());
            throw new AppException(ErrorCode.GOOGLE_TOKEN_INVALID);
        }
        if (idToken == null) {
            throw new AppException(ErrorCode.GOOGLE_TOKEN_INVALID);
        }

        GoogleIdToken.Payload payload = idToken.getPayload();
        if (!Boolean.TRUE.equals(payload.getEmailVerified())) {
            throw new AppException(ErrorCode.GOOGLE_EMAIL_NOT_VERIFIED);
        }

        String googleId = payload.getSubject();
        String email = payload.getEmail();
        String firstName = (String) payload.get("given_name");
        String lastName = (String) payload.get("family_name");
        String picture = (String) payload.get("picture");

        User existing = userRepository.findByGoogleId(googleId)
                .or(() -> userRepository.findUserByEmail(email))
                .orElse(null);

        if (existing != null && existing.getStatus() == UserStatus.SUSPENDED) {
            throw new AppException(ErrorCode.ACCOUNT_SUSPENDED);
        }

        User user;

        if (existing != null) {
            user = existing;
            boolean changed = false;
            if (user.getGoogleId() == null) {
                user.setGoogleId(googleId);
                changed = true;
            }
            if (user.getAvatarUrl() == null && picture != null) {
                user.setAvatarUrl(picture);
                changed = true;
            }
            if (user.getStatus() == UserStatus.PENDING_VERIFICATION) {
                user.setStatus(UserStatus.ACTIVE);
                changed = true;
            }
            if (changed) {
                user = userRepository.save(user);
            }
        } else {
            // User Google hoàn toàn mới: chỉ tạo tài khoản, KHÔNG tự tạo workspace mặc định.
            // Không có company name/company size để đặt tên tử tế như luồng register() thu thập
            // qua form — cứ đăng nhập thẳng vào dashboard sẽ mất bước setup này. Để lastActiveTenantId
            // trống, FE (login-page.tsx) sẽ tự điều hướng user sang /workspace/new để họ tự chọn.
            user = User.builder()
                    .email(EmailNormalizer.normalize(email))
                    .password(passwordEncoder.encode(UUID.randomUUID().toString()))
                    .googleId(googleId)
                    .firstName(firstName)
                    .lastName(lastName)
                    .avatarUrl(picture)
                    .status(UserStatus.ACTIVE)
                    .build();
            user = userRepository.saveAndFlush(user);
        }

        String sessionId = UUID.randomUUID().toString();
        String accessToken = generateToken(user, ACCESS_TOKEN_MINUTES, ChronoUnit.MINUTES, sessionId);
        String refreshToken = generateRefreshTokenAndSave(
                user, sessionId, LocalDateTime.now(ZoneOffset.UTC), client);

        return AuthenticationResponse.builder()
                .userId(user.getId())
                .token(accessToken)
                .refreshToken(refreshToken)
                .authenticated(true)
                .build();
    }

    @Transactional
    public AuthenticationResponse verifyOtp(VerifyOtpRequest request) {
        return verifyOtp(request, ClientInfo.unknown());
    }

    @Transactional
    public AuthenticationResponse verifyOtp(VerifyOtpRequest request, ClientInfo client) {
        if (attemptLimiter.isOtpBlocked(request.getEmail())) {
            throw new AppException(ErrorCode.TOO_MANY_ATTEMPTS);
        }
        OtpVerification otp = otpVerificationRepository
                .findByEmailAndOtpCodeAndIsUsedFalse(request.getEmail(), request.getOtpCode(),
                        OtpPurpose.EMAIL_VERIFICATION)
                .orElse(null);
        if (otp == null || otp.getExpiryTime().isBefore(LocalDateTime.now(ZoneOffset.UTC))) {
            attemptLimiter.recordOtpFailure(request.getEmail());
            throw new AppException(ErrorCode.INVALID_OTP);
        }
        attemptLimiter.clearOtpFailures(request.getEmail());
        otp.setUsed(true);
        otpVerificationRepository.save(otp);

        User user = userRepository.findUserByEmail(request.getEmail())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED));

        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new AppException(ErrorCode.ACCOUNT_SUSPENDED);
        }
        user.setStatus(UserStatus.ACTIVE);
        userRepository.save(user);

        String sessionId = UUID.randomUUID().toString();
        String accessToken = generateToken(user, ACCESS_TOKEN_MINUTES, ChronoUnit.MINUTES, sessionId);
        String refreshToken = generateRefreshTokenAndSave(user, sessionId, LocalDateTime.now(ZoneOffset.UTC), client);

        return AuthenticationResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .userId(user.getId())
                .authenticated(true)
                .build();
    }

    private void generateAndSendOtp(String email, String firstName) {
        String otpCode = String.format("%06d", new SecureRandom().nextInt(1000000));
        OtpVerification otp = OtpVerification.builder()
                .email(EmailNormalizer.normalize(email))
                .otpCode(otpCode)
                .expiryTime(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5))
                .isUsed(false)
                .purpose(OtpPurpose.EMAIL_VERIFICATION)
                .createdAt(LocalDateTime.now(ZoneOffset.UTC))
                .build();
        otpVerificationRepository.save(otp);

        SendOtpEvent event = SendOtpEvent.builder()
                .email(email)
                .otpCode(otpCode)
                .name(firstName != null ? firstName : "Bạn")
                .purpose(OtpPurpose.EMAIL_VERIFICATION.name())
                .build();
        try {
            rabbitTemplate.convertAndSend("auth.otp", event);
            System.out.println("Đã gửi OTP tới {}: " + email);
        } catch (Exception e) {
            log.error("Lỗi khi gửi sự kiện OTP qua RabbitMQ:{}", e.getMessage());
        }

    }

    public void resendOtp(ResendOtpRequest request) {
        userRepository.findUserByEmail(request.getEmail())
                .filter(user -> user.getStatus() == UserStatus.PENDING_VERIFICATION)
                .ifPresent(this::sendVerificationOtpUnlessRecentlySent);
    }

    private void sendVerificationOtpUnlessRecentlySent(User user) {
        LocalDateTime threshold = LocalDateTime.now(ZoneOffset.UTC).minus(OTP_RESEND_COOLDOWN);
        boolean sentRecently = otpVerificationRepository
                .findUnusedByPurposeNewestFirst(EmailNormalizer.normalize(user.getEmail()), OtpPurpose.EMAIL_VERIFICATION)
                .stream()
                .findFirst()
                .map(OtpVerification::getCreatedAt)
                .filter(createdAt -> createdAt.isAfter(threshold))
                .isPresent();
        if (!sentRecently) {
            generateAndSendOtp(user.getEmail(), user.getFirstName());
        }
    }

    private UserDTO respondToDuplicateRegistration(User existing, RegisterRequest request) {
        passwordEncoder.encode(request.getPassword());
        if (existing.getStatus() == UserStatus.PENDING_VERIFICATION) {
            sendVerificationOtpUnlessRecentlySent(existing);
        }
        return UserMapper.toUserDTO(User.builder()
                .id(UUID.randomUUID().toString())
                .email(existing.getEmail())
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .status(UserStatus.PENDING_VERIFICATION)
                .lastActiveTenantId(UUID.randomUUID().toString())
                .build());
    }

    public UserDTO getCurrentUser(String token) throws JOSEException, ParseException {
        JWTClaimsSet claims = verifyAccessToken(token);
        String userId = claims.getStringClaim("userId");

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED));
        UserDTO dto = UserMapper.toUserDTO(user);
        dto.setConversationAccess("ALL_CONVERSATIONS");

        if (user.getLastActiveTenantId() != null) {
            try {
                WorkspaceConfigDto workspaceDetail = workSpaceClient.getSettings(user.getLastActiveTenantId());
                log.info("Fetched workspaceDetail for tenantId={}: {}", user.getLastActiveTenantId(), workspaceDetail);

                if (workspaceDetail != null && workspaceDetail.getAppId() != null) {
                    dto.setAppId(workspaceDetail.getAppId());
                    if(workspaceDetail.getTimezone() != null) {
                        dto.setTimezone(workspaceDetail.getTimezone());
                    }
                }

            } catch (Exception e) {
                log.warn("Could not fetch workspaceDetail from workspace-service for tenantId={}: {}",
                        user.getLastActiveTenantId(), e.getMessage());
            }
            try {

                Map<String, Object> memberDetail = membershipClient.getMemberDetail(user.getLastActiveTenantId(), userId);

                System.out.println(memberDetail);
                if (memberDetail != null) {
                    if (memberDetail.get("id") != null) {
                        dto.setAgentId(String.valueOf(memberDetail.get("id")));
                    }
                    if (memberDetail.get("role") != null) {
                        dto.setTenantRole(String.valueOf(memberDetail.get("role")));
                    }
                }

                String permissionsJson = membershipClient.getMemberPermissionsJson(user.getLastActiveTenantId(), userId);
                if (permissionsJson != null && !permissionsJson.isBlank()) {
                    dto.setPermissions(Collections.singletonList(permissionsJson));
                } else {
                    dto.setPermissions(Collections.emptyList());
                }
                dto.setConversationAccess(resolveConversationAccess(memberDetail, permissionsJson));
            } catch (Exception e) {
                log.warn("Could not fetch memberDetail or permissions from membership-service for userId={}: {}", userId, e.getMessage());
                dto.setConversationAccess("ALL_CONVERSATIONS");
                dto.setPermissions(Collections.emptyList());
            }
        }

        return dto;
    }

    private String resolveConversationAccess(Map<String, Object> memberDetail, String permissionsJson) {
        if (memberDetail != null) {
            Object memberConversationAccess = memberDetail.get("conversationAccess");
            if (memberConversationAccess != null) {
                String value = String.valueOf(memberConversationAccess).trim();
                if (!value.isBlank()) {
                    return value;
                }
            }
        }

        String derivedAccess = extractConversationAccessFromPermissions(permissionsJson);
        return derivedAccess != null ? derivedAccess : "ALL_CONVERSATIONS";
    }

    private String extractConversationAccessFromPermissions(String permissionsJson) {
        if (permissionsJson == null || permissionsJson.isBlank()) {
            return null;
        }

        try {
            JsonNode root = objectMapper.readTree(permissionsJson);
            JsonNode conversationNode = root.get("conversation_access");
            if (conversationNode == null || conversationNode.isNull()) {
                return null;
            }

            String access = conversationNode.path("access").asText("");
            return isValidConversationAccess(access) ? access : null;
        } catch (Exception e) {
            log.debug("Unable to derive conversationAccess from permissions JSON: {}", e.getMessage());
            return null;
        }
    }

    private boolean isValidConversationAccess(String access) {
        return "ALL_CONVERSATIONS".equals(access)
                || "ASSIGNED_TO_THEM_ONLY".equals(access)
                || "ASSIGNED_TO_THEIR_TEAMS_ONLY".equals(access)
                || "ALL_EXCEPT_ASSIGNED_TO".equals(access)
                || "MENTIONS_OR_URL_ONLY".equals(access);
    }

    @Transactional(noRollbackFor = AppException.class)
    public AuthenticationResponse refreshToken(String rawRefreshToken) throws JOSEException, ParseException {
        return refreshToken(rawRefreshToken, ClientInfo.unknown());
    }

    @Transactional(noRollbackFor = AppException.class)
    public AuthenticationResponse refreshToken(String rawRefreshToken, ClientInfo client)
            throws JOSEException, ParseException {
        JWTClaimsSet claims = verifyRefreshToken(rawRefreshToken);
        String jti = claims.getJWTID();
        String userId = claims.getStringClaim("userId");

        userRepository.findById(userId)
                .filter(u -> u.getStatus() == UserStatus.SUSPENDED)
                .ifPresent(u -> {
                    throw new AppException(ErrorCode.ACCOUNT_SUSPENDED);
                });

        UserRefreshToken storedToken = refreshTokenRepository.findByJti(jti)
                .orElseThrow(() -> new AppException(ErrorCode.UNAUTHENTICATED));

        // Xác minh token hash — đảm bảo raw token khớp với hash đã lưu trong DB
        String incomingHash = sha256(rawRefreshToken);
        if (!incomingHash.equals(storedToken.getTokenHash())) {
            log.warn("Token hash mismatch for jti: {}", jti);
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }

        if (storedToken.getRevokedAt() != null) {
            // Token đã bị thu hồi => có thể bị tấn công replay, thu hồi tất cả token của
            // user
            RevokeReason reason = storedToken.getRevokeReason();
            if (reason == null || reason == RevokeReason.ROTATED) {
                log.warn("Refresh token replay detected for user: {}", userId);
                refreshTokenRepository.revokeAllByUserId(userId);
            }
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }

        if (storedToken.getExpiresAt().isBefore(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }

        // Thu hồi token cũ
        storedToken.setRevokedAt(LocalDateTime.now(ZoneOffset.UTC));
        storedToken.setRevokeReason(RevokeReason.ROTATED);
        refreshTokenRepository.save(storedToken);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED));

        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new AppException(ErrorCode.ACCOUNT_SUSPENDED);
        }

        String sessionId = storedToken.effectiveSessionId();
        ClientInfo sessionClient = client.userAgent() != null || client.ipAddress() != null
                ? client
                : new ClientInfo(storedToken.getDeviceInfo(), storedToken.getIpAddress());
        String newAccessToken = generateToken(user, ACCESS_TOKEN_MINUTES, ChronoUnit.MINUTES, sessionId);
        String newRefreshToken = generateRefreshTokenAndSave(user, sessionId, storedToken.getSessionStartedAt(),
                sessionClient);

        return AuthenticationResponse.builder()
                .userId(user.getId())
                .token(newAccessToken)
                .refreshToken(newRefreshToken)
                .authenticated(true)
                .build();
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        try {
            JWTClaimsSet claims = verifyRefreshToken(rawRefreshToken);
            String jti = claims.getJWTID();
            refreshTokenRepository.findByJti(jti)
                    .filter(t -> t.getRevokedAt() == null)
                    .ifPresent(t -> {
                        t.setRevokedAt(LocalDateTime.now(ZoneOffset.UTC));
                        t.setRevokeReason(RevokeReason.LOGOUT);
                        refreshTokenRepository.save(t);
                        sessionRevocationService.revoke(t.effectiveSessionId());
                    });
        } catch (Exception e) {
            log.warn("Logout error (token may already be invalid): {}", e.getMessage());
        }
    }

    @Transactional
    public void changePassword(String accessToken, ChangePasswordRequest request) throws JOSEException, ParseException {
        JWTClaimsSet claims = verifyAccessToken(accessToken);
        String userId = claims.getStringClaim("userId");

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
            throw new AppException(ErrorCode.PASSWORD_INCORRECT);
        }

        if (passwordEncoder.matches(request.getNewPassword(), user.getPassword())) {
            throw new AppException(ErrorCode.PASSWORD_UNCHANGED);
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);

        refreshTokenRepository.revokeAllByUserId(userId);
        tokenRevocationService.revokeSessionsIssuedUntilNow(userId);
    }

    @Transactional
    public UserDTO updateProfile(String accessToken, UpdateProfileRequest request) throws JOSEException, ParseException {
        JWTClaimsSet claims = verifyAccessToken(accessToken);
        String userId = claims.getStringClaim("userId");

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED));

        user.setFirstName(request.getFirstName().trim());
        user.setLastName(blankToNull(request.getLastName()));
        user.setAvatarUrl(blankToNull(request.getAvatarUrl()));
        return UserMapper.toUserDTO(userRepository.save(user));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public void updateLastActiveTenant(String accessToken, String tenantId) throws JOSEException, ParseException {
        JWTClaimsSet claims = verifyAccessToken(accessToken);
        String userId = claims.getStringClaim("userId");

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED));

        user.setLastActiveTenantId(tenantId);
        userRepository.save(user);
    }

    public JWTClaimsSet verifyAccessToken(String token) throws JOSEException, ParseException {
        return verifyToken(token);
    }

    public JWTClaimsSet verifyRefreshToken(String token) throws JOSEException, ParseException {
        JWTClaimsSet claims = verifyToken(token);
        // Đảm bảo token có type "refresh" — không chấp nhận access token
        String type = claims.getStringClaim("type");
        if (!"refresh".equals(type)) {
            log.warn("Expected refresh token but got type: {}", type);
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }
        return claims;
    }

    private JWTClaimsSet verifyToken(String token) throws JOSEException, ParseException {
        SignedJWT signedJWT = SignedJWT.parse(token);
        JWSVerifier verifier = new MACVerifier(JWT_SIGNER_KEY.getBytes());

        if (!signedJWT.verify(verifier)) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }

        Date exp = signedJWT.getJWTClaimsSet().getExpirationTime();
        if (exp == null || exp.before(new Date())) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }

        return signedJWT.getJWTClaimsSet();
    }

    private String generateToken(User user, long amount, ChronoUnit unit, String sessionId) {
        JWSHeader header = new JWSHeader(JWSAlgorithm.HS512);
        JWTClaimsSet claimsSet = new JWTClaimsSet.Builder()
                .subject(user.getId())
                .issuer("nexushub")
                .issueTime(new Date())
                .expirationTime(new Date(Instant.now().plus(amount, unit).toEpochMilli()))
                .jwtID(UUID.randomUUID().toString())
                .claim("userId", user.getId())
                .claim("email", user.getEmail())
                .claim("scope", user.getSystemRole().name())
                .claim("sid", sessionId)
                .build();

        JWSObject jwsObject = new JWSObject(header, new Payload(claimsSet.toJSONObject()));
        try {
            jwsObject.sign(new MACSigner(JWT_SIGNER_KEY.getBytes()));
            return jwsObject.serialize();
        } catch (JOSEException e) {
            throw new RuntimeException("Failed to generate token", e);
        }
    }

    @Transactional
    protected String generateRefreshTokenAndSave(User user, String sessionId, LocalDateTime sessionStartedAt,
            ClientInfo client) {
        String jti = UUID.randomUUID().toString();
        LocalDateTime expiresAt = LocalDateTime.now(ZoneOffset.UTC).plus(REFRESH_TOKEN_DAYS, ChronoUnit.DAYS);

        JWSHeader header = new JWSHeader(JWSAlgorithm.HS512);
        JWTClaimsSet claimsSet = new JWTClaimsSet.Builder()
                .subject(user.getId())
                .issuer("nexushub")
                .issueTime(new Date())
                .expirationTime(new Date(Instant.now().plus(REFRESH_TOKEN_DAYS, ChronoUnit.DAYS).toEpochMilli()))
                .jwtID(jti)
                .claim("userId", user.getId())
                .claim("type", "refresh")
                .build();

        JWSObject jwsObject = new JWSObject(header, new Payload(claimsSet.toJSONObject()));
        try {
            jwsObject.sign(new MACSigner(JWT_SIGNER_KEY.getBytes()));
            String rawToken = jwsObject.serialize();

            // Lưu hash sha-256 của token thay vì raw token để bảo mật
            String tokenHash = sha256(rawToken);

            UserRefreshToken entity = UserRefreshToken.builder()
                    .tenantId("default")
                    .jti(jti)
                    .tokenHash(tokenHash)
                    .expiresAt(expiresAt)
                    .user(user)
                    .sessionId(sessionId)
                    .sessionStartedAt(sessionStartedAt)
                    .deviceInfo(client.userAgent())
                    .ipAddress(client.ipAddress())
                    .build();
            refreshTokenRepository.save(entity);

            return rawToken;
        } catch (JOSEException e) {
            throw new RuntimeException("Failed to generate refresh token", e);
        }
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new RuntimeException("Hash error", e);
        }
    }

}
