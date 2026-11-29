package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.AssignMemberInboxesRequest;
import iuh.fit.conversationservice.dto.request.CreateTeamInboxRequest;
import iuh.fit.conversationservice.dto.request.DeactivateInboxRequest;
import iuh.fit.conversationservice.dto.request.SyncMemberInboxesRequest;
import iuh.fit.conversationservice.dto.request.UpdateTeamInboxRequest;
import iuh.fit.conversationservice.dto.response.InboxAvailabilityResponse;
import iuh.fit.conversationservice.dto.response.InboxDeactivationImpactResponse;
import iuh.fit.conversationservice.dto.response.PageResponse;
import iuh.fit.conversationservice.dto.response.PaginatedTeammateWorkload;
import iuh.fit.conversationservice.dto.response.TeamInboxDetailResponse;
import iuh.fit.conversationservice.dto.response.TeamInboxMemberResponse;
import iuh.fit.conversationservice.dto.response.TeamInboxSummaryResponse;
import iuh.fit.conversationservice.dto.response.TenantInboxResponse;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.service.InboxAvailabilityService;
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
    private final InboxAvailabilityService inboxAvailabilityService;

    @PostMapping
    public ResponseEntity<?> saveTeamInbox(@RequestBody CreateTeamInboxRequest teamInbox) {
        return ResponseEntity.ok(teamInboxService.save(teamInbox));
    }

    @GetMapping("/tenant/{tenantId}")
    public ResponseEntity<?> getInboxesByTenant(@PathVariable String tenantId) {
        return ResponseEntity.ok(teamInboxService.getInboxesByTenantId(tenantId));
    }

    @PostMapping("/members/assign")
    public ResponseEntity<?> assignMemberToInboxes(@RequestBody AssignMemberInboxesRequest request) {
        teamInboxService.createTeamInboxMember(request);
        return ResponseEntity.ok().build();

    }

    @PutMapping("/members/{memberId}/sync")
    public ResponseEntity<List<String>> syncMemberInboxes(
            @PathVariable("memberId") String memberId,
            @RequestBody SyncMemberInboxesRequest request) {
        return ResponseEntity.ok(
                teamInboxService.syncMemberInboxes(memberId, request.getTenantId(), request.getInboxIds()));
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
            @RequestParam("channelId") String channelId) {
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

    @GetMapping("/channel/{channelId}/availability")
    public ResponseEntity<InboxAvailabilityResponse> getChannelAvailability(
            @PathVariable String channelId,
            @RequestParam String tenantId) {
        return ResponseEntity.ok(inboxAvailabilityService.forChannel(tenantId, channelId));
    }

    @GetMapping("/{inboxId}")
    public ResponseEntity<TeamInboxDetailResponse> getInboxById(@PathVariable String inboxId) {
        return ResponseEntity.ok(teamInboxService.getInboxById(inboxId));
    }

    @PatchMapping("/{inboxId}")
    public ResponseEntity<TeamInboxDetailResponse> updateInbox(
            @PathVariable String inboxId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId,
            @RequestBody UpdateTeamInboxRequest request) {
        return ResponseEntity.ok(teamInboxService.updateInbox(inboxId, tenantId, request));
    }

    @GetMapping("/{inboxId}/deactivation-impact")
    public ResponseEntity<InboxDeactivationImpactResponse> getDeactivationImpact(
            @PathVariable String inboxId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId) {
        return ResponseEntity.ok(teamInboxService.getDeactivationImpact(inboxId, tenantId));
    }

    @PatchMapping("/{inboxId}/status")
    public ResponseEntity<TeamInboxDetailResponse> toggleInboxStatus(
            @PathVariable String inboxId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId,
            @RequestBody DeactivateInboxRequest request) {
        return ResponseEntity.ok(teamInboxService.toggleInboxStatus(inboxId, tenantId, request));
    }

    @GetMapping("/tenant/{tenantId}/detailed")
    public ResponseEntity<List<TeamInboxDetailResponse>> getDetailedInboxesByTenant(@PathVariable String tenantId) {
        return ResponseEntity.ok(teamInboxService.getDetailedInboxesByTenantId(tenantId));
    }

    @GetMapping("/tenant/{tenantId}/summaries")
    public ResponseEntity<List<TeamInboxSummaryResponse>> getInboxSummariesByTenant(
            @PathVariable String tenantId) {
        return ResponseEntity.ok(teamInboxService.getInboxSummariesByTenantId(tenantId));
    }

    @GetMapping("/tenant/{tenantId}/detailed/paged")
    public ResponseEntity<PageResponse<TeamInboxDetailResponse>> getDetailedInboxesByTenantPaged(
            @PathVariable String tenantId,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity
                .ok(teamInboxService.getDetailedInboxesByTenantIdPaged(tenantId, query, status, page, size));
    }

    @GetMapping("/tenant/{tenantId}/teammate-workloads")
    public ResponseEntity<PaginatedTeammateWorkload> getTeammateWorkloads(
            @PathVariable String tenantId,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String inboxId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(teamInboxService.getTeammateWorkloadsPaged(tenantId, query, inboxId, page, size));
    }

}
