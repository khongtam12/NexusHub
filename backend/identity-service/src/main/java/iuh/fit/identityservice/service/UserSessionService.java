package iuh.fit.identityservice.service;

import java.util.Collection;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jwt.JWTClaimsSet;
import iuh.fit.identityservice.dto.response.SessionResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.UserRefreshToken;
import iuh.fit.identityservice.model.enums.RevokeReason;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.ParseException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserSessionService {

    private final AuthenticationService authenticationService;
    private final UserRefreshTokenRepository refreshTokenRepository;
    private final SessionRevocationService sessionRevocationService;
    private final TokenRevocationService tokenRevocationService;

    private record Caller(String userId, String sessionId) {
    }

    @Transactional(readOnly = true)
    public List<SessionResponse> listSessions(String accessToken, String rawRefreshToken)
            throws JOSEException, ParseException {
        Caller caller = resolveCaller(accessToken, rawRefreshToken);
        return activeTokens(caller.userId()).stream()
                .map(token -> toResponse(token, caller.sessionId()))
                .sorted(Comparator.comparing(SessionResponse::current).reversed()
                        .thenComparing(SessionResponse::lastActiveAt,
                                Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Transactional
    public void revokeSession(String accessToken, String rawRefreshToken, String sessionId)
            throws JOSEException, ParseException {
        Caller caller = resolveCaller(accessToken, rawRefreshToken);
        if (sessionId.equals(caller.sessionId())) {
            throw new AppException(ErrorCode.SESSION_IS_CURRENT);
        }
        List<UserRefreshToken> tokens = activeTokens(caller.userId()).stream()
                .filter(token -> sessionId.equals(token.effectiveSessionId()))
                .toList();
        if (tokens.isEmpty()) {
            throw new AppException(ErrorCode.SESSION_NOT_FOUND);
        }
        revoke(tokens);
    }

    @Transactional
    public int revokeOtherSessions(String accessToken, String rawRefreshToken) throws JOSEException, ParseException {
        Caller caller = resolveCaller(accessToken, rawRefreshToken);
        if (caller.sessionId() == null) {
            throw new AppException(ErrorCode.SESSION_CURRENT_UNKNOWN);
        }
        List<UserRefreshToken> tokens = activeTokens(caller.userId()).stream()
                .filter(token -> !caller.sessionId().equals(token.effectiveSessionId()))
                .toList();
        revoke(tokens);
        return (int) tokens.stream().map(UserRefreshToken::effectiveSessionId).distinct().count();
    }

    @Transactional
    public void signOutUsers(Collection<String> userIds) {
        for (String userId : userIds) {
            revoke(activeTokens(userId));
            tokenRevocationService.revokeSessionsIssuedUntilNow(userId);
        }
    }

    private void revoke(List<UserRefreshToken> tokens) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        tokens.forEach(token -> {
            token.setRevokedAt(now);
            token.setRevokeReason(RevokeReason.USER_REVOKED);
        });
        refreshTokenRepository.saveAll(tokens);
        sessionRevocationService.revokeAll(tokens.stream().map(UserRefreshToken::effectiveSessionId).toList());
    }

    private List<UserRefreshToken> activeTokens(String userId) {
        return refreshTokenRepository.findByUser_IdAndRevokedAtIsNullAndExpiresAtAfter(
                userId, LocalDateTime.now(ZoneOffset.UTC));
    }

    private Caller resolveCaller(String accessToken, String rawRefreshToken) throws JOSEException, ParseException {
        JWTClaimsSet claims = authenticationService.verifyAccessToken(accessToken);
        String userId = claims.getStringClaim("userId");
        if (userId == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }
        String sessionId = claims.getStringClaim("sid");
        if (sessionId == null) {
            sessionId = sessionFromRefreshToken(userId, rawRefreshToken);
        }
        return new Caller(userId, sessionId);
    }

    private String sessionFromRefreshToken(String userId, String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return null;
        }
        try {
            String jti = authenticationService.verifyRefreshToken(rawRefreshToken).getJWTID();
            return refreshTokenRepository.findByJti(jti)
                    .filter(token -> token.getRevokedAt() == null)
                    .filter(token -> userId.equals(token.getUser().getId()))
                    .map(UserRefreshToken::effectiveSessionId)
                    .orElse(null);
        } catch (Exception e) {
            log.debug("Could not identify the current session from the refresh token: {}", e.getMessage());
            return null;
        }
    }

    private static SessionResponse toResponse(UserRefreshToken token, String currentSessionId) {
        String sessionId = token.effectiveSessionId();
        return new SessionResponse(
                sessionId,
                token.getDeviceInfo(),
                token.getIpAddress(),
                token.getSessionStartedAt(),
                token.getCreatedAt(),
                sessionId.equals(currentSessionId));
    }
}
