package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.AssignMemberInboxesRequest;
import iuh.fit.conversationservice.dto.request.CreateTeamInboxRequest;
import iuh.fit.conversationservice.dto.response.TeamInboxMemberResponse;
import iuh.fit.conversationservice.dto.response.TenantInboxResponse;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.service.TeamInboxService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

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

    @GetMapping("/members/{memberId}")
    public ResponseEntity<List<TenantInboxResponse>> getAllInboxesByMemberId(
            @PathVariable("memberId") String memberId) {

        List<TenantInboxResponse> inboxes = teamInboxService.getAllInboxesByMemberId(memberId);
        return ResponseEntity.ok(inboxes);
    }

    @PostMapping("/map-channel")
    public ResponseEntity<Void> mapChannelToInbox(
            @RequestParam("tenantId") String tenantId,
            @RequestParam("inboxId") String inboxId,
            @RequestParam("channelId") String channelId
    ) {
        teamInboxService.mapChannelToInbox(tenantId, inboxId, channelId);
        return ResponseEntity.ok().build();
    }
    @GetMapping("/{inboxId}/members")
    public ResponseEntity<List<TeamInboxMemberResponse>> getMembersByInboxId(
            @PathVariable String inboxId,
            @RequestParam(required = false) String memberId) {
        return ResponseEntity.ok(teamInboxService.getMembersByInboxId(inboxId, memberId));
    }

    @GetMapping("/{tenantId}/members/{memberId}")
    public ResponseEntity<List<TeamInboxMemberResponse>> getMembersByTenantAndAgentId(
            @PathVariable String tenantId,
            @PathVariable String memberId) {
        return ResponseEntity.ok(teamInboxService.getMembersByTenantAndAgentId(tenantId, memberId));
    }



}
