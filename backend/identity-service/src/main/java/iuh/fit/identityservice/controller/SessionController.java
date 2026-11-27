package iuh.fit.identityservice.controller;

import com.nimbusds.jose.JOSEException;
import iuh.fit.identityservice.dto.response.ApiResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.service.UserSessionService;
import iuh.fit.identityservice.util.CookieUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.text.ParseException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/v1/auth/sessions")
@RequiredArgsConstructor
public class SessionController {

    private static final Set<ErrorCode> BAD_REQUEST_CODES =
            Set.of(ErrorCode.SESSION_IS_CURRENT, ErrorCode.SESSION_CURRENT_UNKNOWN);

    private final UserSessionService userSessionService;

    private interface SessionAction {
        Object run(String accessToken) throws Exception;
    }

    @GetMapping
    public ResponseEntity<?> listSessions(
            @CookieValue(value = "access_token", required = false) String cookieToken,
            @CookieValue(value = "refresh_token", required = false) String refreshToken,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        return handle(cookieToken, authHeader, token -> userSessionService.listSessions(token, refreshToken));
    }

    @DeleteMapping("/{sessionId}")
    public ResponseEntity<?> revokeSession(
            @PathVariable String sessionId,
            @CookieValue(value = "access_token", required = false) String cookieToken,
            @CookieValue(value = "refresh_token", required = false) String refreshToken,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        return handle(cookieToken, authHeader, token -> {
            userSessionService.revokeSession(token, refreshToken, sessionId);
            return "Đã đăng xuất thiết bị";
        });
    }

    @PostMapping("/revoke-others")
    public ResponseEntity<?> revokeOtherSessions(
            @CookieValue(value = "access_token", required = false) String cookieToken,
            @CookieValue(value = "refresh_token", required = false) String refreshToken,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        return handle(cookieToken, authHeader,
                token -> Map.of("revoked", userSessionService.revokeOtherSessions(token, refreshToken)));
    }

    private ResponseEntity<?> handle(String cookieToken, String authHeader, SessionAction action) {
        String token = CookieUtil.extractToken(cookieToken, authHeader);
        if (token == null) {
            return error(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHENTICATED);
        }
        try {
            return ResponseEntity.ok(ApiResponse.success(action.run(token)));
        } catch (AppException e) {
            ErrorCode code = e.getErrorCode();
            if (code == ErrorCode.SESSION_NOT_FOUND) {
                return error(HttpStatus.NOT_FOUND, code);
            }
            if (BAD_REQUEST_CODES.contains(code)) {
                return error(HttpStatus.BAD_REQUEST, code);
            }
            return error(HttpStatus.UNAUTHORIZED, code);
        } catch (JOSEException | ParseException e) {
            return error(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHENTICATED);
        } catch (Exception e) {
            String traceId = UUID.randomUUID().toString();
            log.error("Session request failed traceId={}", traceId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "code", "INTERNAL_ERROR", "message", "An unexpected error occurred. Please try again.",
                    "traceId", traceId));
        }
    }

    private static ResponseEntity<?> error(HttpStatus status, ErrorCode code) {
        return ResponseEntity.status(status).body(Map.of(
                "code", code.name(), "message", code.getMessage(), "traceId", UUID.randomUUID().toString()));
    }
}
