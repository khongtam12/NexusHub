package iuh.fit.membershipservice.controller;

import iuh.fit.membershipservice.dto.request.InvitationRequest;
import iuh.fit.membershipservice.service.InvitationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.NoSuchAlgorithmException;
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
    public ResponseEntity<?> acceptInvitation(@RequestParam String token) throws NoSuchAlgorithmException {
        String tenantId = invitationService.acceptInvitation(token);
        return ResponseEntity.ok(Map.of("tenantId", tenantId));
    }
}
