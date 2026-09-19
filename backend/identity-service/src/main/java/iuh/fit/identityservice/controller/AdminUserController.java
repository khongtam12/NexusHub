package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.request.ChangeSystemRoleRequest;
import iuh.fit.identityservice.dto.response.AdminUserResponse;
import iuh.fit.identityservice.dto.response.ApiResponse;
import iuh.fit.identityservice.security.AdminActor;
import iuh.fit.identityservice.service.AdminUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    @PatchMapping("/{userId}/system-role")
    public ResponseEntity<ApiResponse<AdminUserResponse>> changeSystemRole(
            @PathVariable String userId,
            @Valid @RequestBody ChangeSystemRoleRequest request,
            @AuthenticationPrincipal AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(adminUserService.changeSystemRole(
                userId, request.getSystemRole(), request.getReason(), actor)));
    }
}
