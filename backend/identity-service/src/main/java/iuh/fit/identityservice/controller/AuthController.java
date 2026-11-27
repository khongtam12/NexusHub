package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.request.*;
import iuh.fit.identityservice.dto.response.ApiResponse;
import iuh.fit.identityservice.dto.response.AuthenticationResponse;
import iuh.fit.identityservice.dto.response.UserDTO;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.service.AuthenticationService;
import iuh.fit.identityservice.service.PasswordResetService;
import iuh.fit.identityservice.util.CookieUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthenticationService authService;
    private final PasswordResetService passwordResetService;
    private final CookieUtil cookieUtil;


    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody AuthenticationRequest request,
                                   HttpServletRequest httpRequest,
                                   HttpServletResponse response) {
        try {
            AuthenticationResponse authRes = authService.authenticate(request, ClientInfo.from(httpRequest));
            cookieUtil.setAuthCookies(response, authRes);
            return ResponseEntity.ok(ApiResponse.success(Map.of(
                    "userId", authRes.getUserId(),
                    "authenticated", authRes.isAuthenticated()
            )));
        } catch (AppException e) {
            ErrorCode errorCode = e.getErrorCode();
            HttpStatus status = errorCode == ErrorCode.TOO_MANY_ATTEMPTS
                    ? HttpStatus.TOO_MANY_REQUESTS
                    : (errorCode == ErrorCode.UNAUTHENTICATED || errorCode == ErrorCode.USER_NOT_EXISTED)
                            ? HttpStatus.UNAUTHORIZED : HttpStatus.BAD_REQUEST;
            return error(status, errorCode, errorCode.getMessage());
        } catch (Exception e) {
            throw new IllegalStateException("Login failed", e);
        }
    }


    @PostMapping("/google")
    public ResponseEntity<?> loginWithGoogle(@RequestBody GoogleLoginRequest request,
                                              HttpServletRequest httpRequest,
                                              HttpServletResponse response) {
        try {
            AuthenticationResponse authRes = authService.authenticateWithGoogle(request, ClientInfo.from(httpRequest));
            cookieUtil.setAuthCookies(response, authRes);
            return ResponseEntity.ok(ApiResponse.success(Map.of(
                    "userId", authRes.getUserId(),
                    "authenticated", authRes.isAuthenticated()
            )));
        } catch (AppException e) {
            ErrorCode errorCode = e.getErrorCode();
            HttpStatus status = (errorCode == ErrorCode.UNAUTHENTICATED
                    || errorCode == ErrorCode.GOOGLE_TOKEN_INVALID
                    || errorCode == ErrorCode.GOOGLE_EMAIL_NOT_VERIFIED)
                    ? HttpStatus.UNAUTHORIZED : HttpStatus.BAD_REQUEST;
            return error(status, errorCode, errorCode.getMessage());
        } catch (Exception e) {
            throw new IllegalStateException("Google login failed", e);
        }
    }


    @PostMapping("/register")
    public ResponseEntity<ApiResponse<UserDTO>> register(@RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(authService.register(request)));
    }
    @PostMapping("/verify-otp")
    public ResponseEntity<?> verifyOtp(@RequestBody VerifyOtpRequest request, HttpServletRequest httpRequest,
                                       HttpServletResponse response) {
        try {
            AuthenticationResponse authRes = authService.verifyOtp(request, ClientInfo.from(httpRequest));
            cookieUtil.setAuthCookies(response, authRes);
            return ResponseEntity.ok(ApiResponse.success(Map.of(
                    "userId",authRes.getUserId(),
                    "authenticated", true
            )));
        }catch (AppException e){
            HttpStatus status = e.getErrorCode() == ErrorCode.TOO_MANY_ATTEMPTS
                    ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.BAD_REQUEST;
            return error(status, e.getErrorCode(), e.getErrorCode().getMessage());
        }catch (Exception e){
            throw new IllegalStateException("OTP verification failed", e);
        }

    }
    @PostMapping("/resend-otp")
    public ResponseEntity<?> resendOtp(@RequestBody ResendOtpRequest request){
        try {
            authService.resendOtp(request);
            return ResponseEntity.ok(ApiResponse.success("Mã OTP mới đã được gửi đến email của bạn."));

        } catch (AppException e) {
            throw e;
        } catch (Exception e){
            throw new IllegalStateException("Unable to resend OTP", e);
        }
}

    @PostMapping("/forgot-password")
    public ResponseEntity<ApiResponse<String>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordResetService.requestReset(request.getEmail());
        return ResponseEntity.ok(ApiResponse.success(
                "If this email address is registered, a password reset code has been sent."));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<ApiResponse<String>> resetPassword(@Valid @RequestBody ResetPasswordRequest request,
                                                             HttpServletResponse response) {
        passwordResetService.resetPassword(request);
        cookieUtil.clearAuthCookies(response);
        return ResponseEntity.ok(ApiResponse.success("Password reset successfully. Sign in with your new password."));
    }

    @GetMapping("/me")
    public ResponseEntity<?> getCurrentUser(
            @CookieValue(value = "access_token", required = false) String cookieToken,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        String token = CookieUtil.extractToken(cookieToken, authHeader);
        if (token == null) {
            return error(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHENTICATED, "Authentication token not found.");
        }

        try {
            UserDTO user = authService.getCurrentUser(token);
            return ResponseEntity.ok(ApiResponse.success(user));
        } catch (AppException e) {
            return error(HttpStatus.UNAUTHORIZED, e.getErrorCode(), e.getErrorCode().getMessage());
        } catch (Exception e) {
            throw new IllegalStateException("Unable to load the current user", e);
        }
    }


    @PatchMapping("/me")
    public ResponseEntity<?> updateCurrentUser(
            @CookieValue(value = "access_token", required = false) String cookieToken,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @Valid @RequestBody UpdateProfileRequest request) {

        String token = CookieUtil.extractToken(cookieToken, authHeader);
        if (token == null) {
            return error(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHENTICATED, "Authentication token not found.");
        }

        try {
            return ResponseEntity.ok(ApiResponse.success(authService.updateProfile(token, request)));
        } catch (AppException e) {
            return error(HttpStatus.UNAUTHORIZED, e.getErrorCode(), e.getErrorCode().getMessage());
        } catch (Exception e) {
            throw new IllegalStateException("Profile update failed", e);
        }
    }


    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(
            @CookieValue(value = "refresh_token", required = false) String refreshToken,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {

        if (refreshToken == null || refreshToken.isBlank()) {
            return error(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHENTICATED, "Refresh token not found.");
        }

        try {
            AuthenticationResponse authRes = authService.refreshToken(refreshToken, ClientInfo.from(httpRequest));
            cookieUtil.setAuthCookies(response, authRes);
            return ResponseEntity.ok(ApiResponse.success(Map.of(
                    "userId", authRes.getUserId(),
                    "authenticated", authRes.isAuthenticated()
            )));
        } catch (AppException e) {
            cookieUtil.clearAuthCookies(response);
            return error(HttpStatus.UNAUTHORIZED, e.getErrorCode(), e.getErrorCode().getMessage());
        } catch (Exception e) {
            cookieUtil.clearAuthCookies(response);
            throw new IllegalStateException("Token refresh failed", e);
        }
    }


    @PostMapping("/logout")
    public ResponseEntity<?> logout(
            @CookieValue(value = "refresh_token", required = false) String refreshToken,
            HttpServletResponse response) {

        if (refreshToken != null && !refreshToken.isBlank()) {
            authService.logout(refreshToken);
        }
        cookieUtil.clearAuthCookies(response);
        return ResponseEntity.ok(ApiResponse.success("Signed out successfully."));
    }


    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(
            @CookieValue(value = "access_token", required = false) String cookieToken,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletResponse response) {

        String token = CookieUtil.extractToken(cookieToken, authHeader);
        if (token == null) {
            return error(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHENTICATED, "Authentication token not found.");
        }

        try {
            authService.changePassword(token, request);
            cookieUtil.clearAuthCookies(response);
            return ResponseEntity.ok(ApiResponse.success("Password changed successfully."));
        } catch (AppException e) {
            boolean clientError = e.getErrorCode() == ErrorCode.PASSWORD_INCORRECT
                    || e.getErrorCode() == ErrorCode.PASSWORD_UNCHANGED;
            HttpStatus status = clientError ? HttpStatus.BAD_REQUEST : HttpStatus.UNAUTHORIZED;
            return error(status, e.getErrorCode(), e.getErrorCode().getMessage());
        } catch (Exception e) {
            throw new IllegalStateException("Password change failed", e);
        }
    }

    @PutMapping("/active-tenant")
    public ResponseEntity<?> updateActiveTenant(
            @CookieValue(value = "access_token", required = false) String cookieToken,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody java.util.Map<String, String> requestBody) {

        String token = CookieUtil.extractToken(cookieToken, authHeader);
        if (token == null) {
            return error(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHENTICATED, "Authentication token not found.");
        }

        String tenantId = requestBody.get("tenantId");
        if (tenantId == null || tenantId.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of(
                    "code", "TENANT_ID_REQUIRED", "message", "tenantId is required",
                    "traceId", UUID.randomUUID().toString()));
        }

        try {
            authService.updateLastActiveTenant(token, tenantId);
            return ResponseEntity.ok(ApiResponse.success("Workspace updated successfully."));
        } catch (AppException e) {
            return error(HttpStatus.UNAUTHORIZED, e.getErrorCode(), e.getErrorCode().getMessage());
        } catch (Exception e) {
            throw new IllegalStateException("Active workspace update failed", e);
        }
    }

    private ResponseEntity<Map<String, String>> error(HttpStatus status, ErrorCode code, String message) {
        return ResponseEntity.status(status).body(Map.of(
                "code", code.name(), "message", message, "traceId", UUID.randomUUID().toString()));
    }
}
