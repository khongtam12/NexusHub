package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.request.InternalAuditLogRequest;
import iuh.fit.identityservice.dto.response.ApiResponse;
import iuh.fit.identityservice.dto.response.InternalActorResponse;
import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.security.AdminActor;
import iuh.fit.identityservice.service.AdminAuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

@RestController
@RequestMapping("/internal/admin")
@RequiredArgsConstructor
public class InternalAdminController {

    private final UserRepository userRepository;
    private final AdminAuditService auditService;

    @GetMapping("/actors/{userId}")
    public ResponseEntity<ApiResponse<InternalActorResponse>> getActor(@PathVariable String userId) {
        Optional<User> found = userRepository.findById(userId)
                .filter(user -> user.getStatus() == UserStatus.ACTIVE);
        if (found.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        User user = found.get();
        return ResponseEntity.ok(ApiResponse.success(
                new InternalActorResponse(user.getId(), user.getEmail(), user.getSystemRole())));
    }

    @PostMapping("/audit-logs")
    public ResponseEntity<ApiResponse<Void>> recordAuditLog(@RequestBody InternalAuditLogRequest request) {
        AdminActor actor = new AdminActor(request.actorUserId(), request.actorEmail(), request.actorRole());

        auditService.record(AdminAuditLog.builder()
                .action(request.action())
                .targetType(request.targetType())
                .targetId(request.targetId())
                .valueBefore(request.valueBefore())
                .valueAfter(request.valueAfter())
                .reason(request.reason())
                .outcome(request.outcome())
                .ipAddress(request.ipAddress())
                .userAgent(request.userAgent())
                .build(), actor);

        return ResponseEntity.ok(ApiResponse.success(null));
    }
}
