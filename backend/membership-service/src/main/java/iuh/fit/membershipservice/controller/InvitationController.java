package iuh.fit.membershipservice.controller;

import iuh.fit.membershipservice.dto.request.InvitationRequest;
import iuh.fit.membershipservice.dto.response.TenantInvitationResponse;
import iuh.fit.membershipservice.model.TenantInvitation;
import iuh.fit.membershipservice.service.InvitationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/member/invitation")
public class InvitationController {
    private final InvitationService invitationService;

    public InvitationController(InvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @PostMapping("/send")
    public ResponseEntity<?> inviteMember(@RequestBody InvitationRequest rq) throws NoSuchAlgorithmException {
        invitationService.sendInvitation(rq);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/accept")
    public ResponseEntity<?> acceptInvitation(
            @RequestParam String token,
            @RequestHeader(value = "X-User-Id", required = false) String currentUserId) throws NoSuchAlgorithmException {
        String tenantId = invitationService.acceptInvitation(token, currentUserId);
        return ResponseEntity.ok(Map.of("tenantId", tenantId));
    }
    @GetMapping("/tenant/{tenantId}/pending")
    public ResponseEntity<List<TenantInvitationResponse>> getPendingInvitations(
            @PathVariable String tenantId,
            @RequestParam(required = false) String agentId) {
        List<TenantInvitationResponse> list = invitationService
                .getPendingInvitationsByTenantId(tenantId, agentId);
        return ResponseEntity.ok(list);
    }
    @PostMapping("/{invitationId}/resend")
    public ResponseEntity<String> resendInvitation(@PathVariable String invitationId) throws NoSuchAlgorithmException {
        invitationService.resendInvitation(invitationId);
        return ResponseEntity.ok("Resent successfully");
    }
    @DeleteMapping("/{invitationId}")
    public ResponseEntity<String> revokeInvitation(@PathVariable String invitationId) {
        invitationService.revokeInvitation(invitationId);
        return ResponseEntity.ok("Revoked successfully");
    }

}
