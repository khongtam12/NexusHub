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

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthenticationService authService;
    private final PasswordResetService passwordResetService;
    private final CookieUtil cookieUtil;


    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody AuthenticationRequest request,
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
            return ResponseEntity.status(status).body(ApiResponse.builder()
                    .status(errorCode.getCode())
                    .message(errorCode.getMessage())
                    .build());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiResponse.builder()
                    .status(ErrorCode.UNCATEGORIZED_EXCEPTION.getCode())
                    .message("Đăng nhập thất bại, vui lòng thử lại sau")
                    .build());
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
            return ResponseEntity.status(status).body(ApiResponse.builder()
                    .status(errorCode.getCode())
                    .message(errorCode.getMessage())
                    .build());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiResponse.builder()
                    .status(ErrorCode.UNCATEGORIZED_EXCEPTION.getCode())
                    .message("Đăng nhập Google thất bại, vui lòng thử lại sau")
                    .build());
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
            return ResponseEntity.status(status).body(ApiResponse.builder()
                    .status(e.getErrorCode().getCode())
                    .message(e.getErrorCode().getMessage())
                    .build()
            );
        }catch (Exception e){
            return ResponseEntity.internalServerError().body(ApiResponse.builder().status(500)
                    .message("Xác thực OTP thất bại. Vui lòng thử lại sau")
            .build());
        }

    }
    @PostMapping("/resend-otp")
    public ResponseEntity<?> resendOtp(@RequestBody ResendOtpRequest request){
        try {
            authService.resendOtp(request);
            return ResponseEntity.ok(ApiResponse.success("Mã OTP mới đã được gửi đến email của bạn."));

        }catch (Exception e){
            return ResponseEntity.badRequest().body(ApiResponse.builder()
                    .status(400)
                    .message(e.getMessage())
                    .build()
            );
        }
}

    @PostMapping("/forgot-password")
    public ResponseEntity<ApiResponse<String>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordResetService.requestReset(request.getEmail());
        return ResponseEntity.ok(ApiResponse.success(
                "Nếu email này đã đăng ký tài khoản, mã đặt lại mật khẩu đã được gửi tới hộp thư."));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<ApiResponse<String>> resetPassword(@Valid @RequestBody ResetPasswordRequest request,
                                                             HttpServletResponse response) {
        passwordResetService.resetPassword(request);
        cookieUtil.clearAuthCookies(response);
        return ResponseEntity.ok(ApiResponse.success("Đặt lại mật khẩu thành công. Hãy đăng nhập bằng mật khẩu mới."));
    }

    @GetMapping("/me")
    public ResponseEntity<?> getCurrentUser(
            @CookieValue(value = "access_token", required = false) String cookieToken,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        String token = CookieUtil.extractToken(cookieToken, authHeader);
        if (token == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.builder()
                    .status(ErrorCode.UNAUTHENTICATED.getCode())
                    .message("Không tìm thấy token xác thực")
                    .build());
        }

        try {
            UserDTO user = authService.getCurrentUser(token);
            return ResponseEntity.ok(ApiResponse.success(user));
        } catch (AppException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.builder()
                    .status(e.getErrorCode().getCode())
                    .message(e.getErrorCode().getMessage())
                    .build());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiResponse.builder()
                    .status(ErrorCode.UNCATEGORIZED_EXCEPTION.getCode())
                    .message(e.getMessage())
                    .build());
        }
    }


    @PatchMapping("/me")
    public ResponseEntity<?> updateCurrentUser(
            @CookieValue(value = "access_token", required = false) String cookieToken,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @Valid @RequestBody UpdateProfileRequest request) {

        String token = CookieUtil.extractToken(cookieToken, authHeader);
        if (token == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.builder()
                    .status(ErrorCode.UNAUTHENTICATED.getCode())
                    .message("Không tìm thấy token xác thực")
                    .build());
        }

        try {
            return ResponseEntity.ok(ApiResponse.success(authService.updateProfile(token, request)));
        } catch (AppException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.builder()
                    .status(e.getErrorCode().getCode())
                    .message(e.getErrorCode().getMessage())
                    .build());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiResponse.builder()
                    .status(ErrorCode.UNCATEGORIZED_EXCEPTION.getCode())
                    .message("Cập nhật hồ sơ thất bại")
                    .build());
        }
    }


    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(
            @CookieValue(value = "refresh_token", required = false) String refreshToken,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {

        if (refreshToken == null || refreshToken.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.builder()
                    .status(ErrorCode.UNAUTHENTICATED.getCode())
                    .message("Refresh token không tồn tại")
                    .build());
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
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.builder()
                    .status(e.getErrorCode().getCode())
                    .message(e.getErrorCode().getMessage())
                    .build());
        } catch (Exception e) {
            cookieUtil.clearAuthCookies(response);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiResponse.builder()
                    .status(ErrorCode.UNCATEGORIZED_EXCEPTION.getCode())
                    .message("Làm mới token thất bại")
                    .build());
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
        return ResponseEntity.ok(ApiResponse.success("Đăng xuất thành công"));
    }


    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(
            @CookieValue(value = "access_token", required = false) String cookieToken,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletResponse response) {

        String token = CookieUtil.extractToken(cookieToken, authHeader);
        if (token == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.builder()
                    .status(ErrorCode.UNAUTHENTICATED.getCode())
                    .message("Không tìm thấy token xác thực")
                    .build());
        }

        try {
            authService.changePassword(token, request);
            cookieUtil.clearAuthCookies(response);
            return ResponseEntity.ok(ApiResponse.success("Đổi mật khẩu thành công"));
        } catch (AppException e) {
            boolean clientError = e.getErrorCode() == ErrorCode.PASSWORD_INCORRECT
                    || e.getErrorCode() == ErrorCode.PASSWORD_UNCHANGED;
            HttpStatus status = clientError ? HttpStatus.BAD_REQUEST : HttpStatus.UNAUTHORIZED;
            return ResponseEntity.status(status).body(ApiResponse.builder()
                    .status(e.getErrorCode().getCode())
                    .message(e.getErrorCode().getMessage())
                    .build());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiResponse.builder()
                    .status(ErrorCode.UNCATEGORIZED_EXCEPTION.getCode())
                    .message("Đổi mật khẩu thất bại")
                    .build());
        }
    }

    @PutMapping("/active-tenant")
    public ResponseEntity<?> updateActiveTenant(
            @CookieValue(value = "access_token", required = false) String cookieToken,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody java.util.Map<String, String> requestBody) {

        String token = CookieUtil.extractToken(cookieToken, authHeader);
        if (token == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.builder()
                    .status(ErrorCode.UNAUTHENTICATED.getCode())
                    .message("Không tìm thấy token xác thực")
                    .build());
        }

        String tenantId = requestBody.get("tenantId");
        if (tenantId == null || tenantId.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.builder()
                    .status(400)
                    .message("tenantId is required")
                    .build());
        }

        try {
            authService.updateLastActiveTenant(token, tenantId);
            return ResponseEntity.ok(ApiResponse.success("Cập nhật workspace thành công"));
        } catch (AppException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.builder()
                    .status(e.getErrorCode().getCode())
                    .message(e.getErrorCode().getMessage())
                    .build());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiResponse.builder()
                    .status(ErrorCode.UNCATEGORIZED_EXCEPTION.getCode())
                    .message("Cập nhật workspace thất bại")
                    .build());
        }
    }
}
