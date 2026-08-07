package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.AssignMemberInboxesRequest;
import iuh.fit.conversationservice.dto.request.CreateTeamInboxRequest;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.service.TeamInboxService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/team-inboxes")
@RequiredArgsConstructor
public class TeamInboxController {
    private final TeamInboxService teamInboxService;

    @PostMapping
    public ResponseEntity<?> saveTeamInbox(@RequestBody CreateTeamInboxRequest teamInbox) {
        return ResponseEntity.ok(teamInboxService.save(teamInbox));
    }

    @GetMapping("/tenant/{tenantId}")
    public ResponseEntity<?> getInboxesByTenant(@PathVariable String tenantId) {
        return ResponseEntity.ok(teamInboxService.getInboxesByTenantId(tenantId));
    }
    @PostMapping("/members/assign")
    public ResponseEntity<?> assignMemberToInboxes(@RequestBody AssignMemberInboxesRequest request){
        teamInboxService.createTeamInboxMember(request);
        return ResponseEntity.ok().build();

    }


}
