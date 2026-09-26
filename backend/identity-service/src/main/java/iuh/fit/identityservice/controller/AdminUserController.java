package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.request.ChangeSystemRoleRequest;
import iuh.fit.identityservice.dto.request.ChangeUserStatusRequest;
import iuh.fit.identityservice.dto.request.ForceLogoutRequest;
import iuh.fit.identityservice.dto.request.SendPasswordResetRequest;
import iuh.fit.identityservice.dto.response.AdminUserResponse;
import iuh.fit.identityservice.dto.response.AdminUserDetailResponse;
import iuh.fit.identityservice.dto.response.AdminUserStatsResponse;
import iuh.fit.identityservice.dto.response.ApiResponse;
import iuh.fit.identityservice.dto.response.PageResponse;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.security.AdminActor;
import iuh.fit.identityservice.service.AdminUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private static final int MAX_PAGE_SIZE = 100;

    private final AdminUserService adminUserService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<AdminUserResponse>>> search(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) SystemRole systemRole,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        // Tài khoản cũ chưa có createdAt nên phải đẩy null xuống cuối, và sắp theo email
        // để thứ tự ổn định giữa các lần gọi.
        PageRequest pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Order.desc("createdAt").nullsLast(), Sort.Order.asc("email")));

        return ResponseEntity.ok(ApiResponse.success(PageResponse.of(
                adminUserService.search(query, status, systemRole, pageable), r -> r)));
    }

    @GetMapping("/stats")
    public ResponseEntity<ApiResponse<AdminUserStatsResponse>> stats() {
        return ResponseEntity.ok(ApiResponse.success(adminUserService.stats()));
    }

    @GetMapping("/{userId}")
    public ResponseEntity<ApiResponse<AdminUserDetailResponse>> getById(@PathVariable String userId) {
        return ResponseEntity.ok(ApiResponse.success(adminUserService.getById(userId)));
    }

    @PostMapping("/{userId}/force-logout")
    public ResponseEntity<ApiResponse<Void>> forceLogout(
            @PathVariable String userId,
            @Valid @RequestBody ForceLogoutRequest request,
            @AuthenticationPrincipal AdminActor actor) {
        adminUserService.forceLogout(userId, request.getReason(), actor);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PostMapping("/{userId}/send-password-reset")
    public ResponseEntity<ApiResponse<Void>> sendPasswordReset(
            @PathVariable String userId,
            @Valid @RequestBody SendPasswordResetRequest request,
            @AuthenticationPrincipal AdminActor actor) {
        adminUserService.sendPasswordReset(userId, request.getReason(), actor);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PatchMapping("/{userId}/status")
    public ResponseEntity<ApiResponse<AdminUserResponse>> changeStatus(
            @PathVariable String userId,
            @Valid @RequestBody ChangeUserStatusRequest request,
            @AuthenticationPrincipal AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(adminUserService.changeStatus(
                userId, request.getStatus(), request.getReason(), actor)));
    }

    @PatchMapping("/{userId}/system-role")
    public ResponseEntity<ApiResponse<AdminUserResponse>> changeSystemRole(
            @PathVariable String userId,
            @Valid @RequestBody ChangeSystemRoleRequest request,
            @AuthenticationPrincipal AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(adminUserService.changeSystemRole(
                userId, request.getSystemRole(), request.getReason(), actor)));
    }
}
