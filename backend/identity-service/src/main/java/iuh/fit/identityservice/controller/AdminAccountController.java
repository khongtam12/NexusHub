package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.request.CreateAdminAccountRequest;
import iuh.fit.identityservice.dto.response.AdminUserResponse;
import iuh.fit.identityservice.dto.response.ApiResponse;
import iuh.fit.identityservice.security.AdminActor;
import iuh.fit.identityservice.service.AdminUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/accounts")
@RequiredArgsConstructor
public class AdminAccountController {

    private final AdminUserService adminUserService;

    @PostMapping
    public ResponseEntity<ApiResponse<AdminUserResponse>> create(
            @Valid @RequestBody CreateAdminAccountRequest request,
            @AuthenticationPrincipal AdminActor actor) {
        AdminUserResponse created = adminUserService.createAdminAccount(
                request.getEmail(),
                request.getPassword(),
                request.getFirstName(),
                request.getLastName(),
                request.getSystemRole(),
                request.getReason(),
                actor);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(created));
    }
}
