package iuh.fit.membershipservice.controller;

import iuh.fit.membershipservice.dto.request.BulkInvitationRequest;
import iuh.fit.membershipservice.dto.request.InvitationRequest;
import iuh.fit.membershipservice.dto.response.BulkInvitationResponse;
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
    public ResponseEntity<?> inviteMember(
            @RequestBody InvitationRequest rq,
            @RequestHeader(value = "X-User-Id", required = false) String callerId) throws NoSuchAlgorithmException {
        invitationService.sendInvitation(rq, callerId);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/bulk")
    public ResponseEntity<BulkInvitationResponse> bulkInviteMembers(
            @RequestBody BulkInvitationRequest rq,
            @RequestHeader(value = "X-User-Id", required = false) String callerId) throws NoSuchAlgorithmException {
        return ResponseEntity.ok(invitationService.bulkSendInvitations(rq, callerId));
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
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String state,
            @RequestHeader(value = "X-User-Id", required = false) String callerId) {
        List<TenantInvitationResponse> list = invitationService
                .getPendingInvitationsByTenantId(tenantId, callerId, query, state);
        return ResponseEntity.ok(list);
    }

    @PostMapping("/{invitationId}/resend")
    public ResponseEntity<Map<String, String>> resendInvitation(
            @PathVariable String invitationId,
            @RequestHeader(value = "X-User-Id", required = false) String callerId) throws NoSuchAlgorithmException {
        String inviteLink = invitationService.resendInvitation(invitationId, callerId);
        return ResponseEntity.ok(Map.of("message", "Resent successfully", "inviteLink", inviteLink));
    }
    @DeleteMapping("/{invitationId}")
    public ResponseEntity<String> revokeInvitation(
            @PathVariable String invitationId,
            @RequestHeader(value = "X-User-Id", required = false) String callerId) {
        invitationService.revokeInvitation(invitationId, callerId);
        return ResponseEntity.ok("Revoked successfully");
    }

}
