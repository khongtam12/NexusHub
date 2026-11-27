package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.response.ApiResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.service.WorkspaceSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth/workspace-sessions")
@RequiredArgsConstructor
public class WorkspaceSessionController {

    private final WorkspaceSessionService workspaceSessionService;

    @PostMapping("/sign-out-all")
    public ResponseEntity<?> signOutTeammates(
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {
        try {
            int signedOut = workspaceSessionService.signOutTeammates(tenantId, userId);
            return ResponseEntity.ok(ApiResponse.success(Map.of("signedOut", signedOut)));
        } catch (AppException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "code", e.getErrorCode().name(), "message", e.getErrorCode().getMessage(),
                    "traceId", UUID.randomUUID().toString()));
        }
    }
}
