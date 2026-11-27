package iuh.fit.membershipservice.controller;

import iuh.fit.membershipservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.membershipservice.dto.request.QuickUpdateTeammateRequest;
import iuh.fit.membershipservice.dto.request.SyncMemberInboxesRequest;
import iuh.fit.membershipservice.dto.request.UpdateMemberPermissionsRequest;
import iuh.fit.membershipservice.dto.response.PagedTeammatesResponse;
import iuh.fit.membershipservice.dto.response.TeammateResponse;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.SeatType;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.service.MemberService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/member")
public class MemberController {
    private final MemberService memberService;

    public MemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    @GetMapping
    public String get() {
        return "member";
    }

    @PostMapping
    public ResponseEntity<TenantMember> create(@RequestBody CreateTenantMemberRequest request) {
        TenantMember tenantMember = memberService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(tenantMember);
    }

    @GetMapping("/agent")
    public ResponseEntity<String> getAgentByUserIdAndTenantId(@RequestParam String userId,
            @RequestParam String tenantId) {
        return ResponseEntity.status(HttpStatus.OK).body(memberService.getAgentByUserIdAndTenantId(userId, tenantId));
    }

    @GetMapping("/user/{userId}")
    public ResponseEntity<List<TenantMember>> getMembershipsByUserId(@PathVariable String userId) {
        List<TenantMember> memberships = memberService.getMembershipsByUserId(userId);
        return ResponseEntity.ok(memberships);
    }

    @GetMapping("/tenant/{tenantId}/user/{userId}/detail")
    public ResponseEntity<TenantMember> getMemberDetail(
            @PathVariable String tenantId,
            @PathVariable String userId) {
        TenantMember member = memberService.getMemberByTenantIdAndUserId(tenantId, userId);
        return ResponseEntity.ok(member);
    }

    @GetMapping("/tenant/{tenantId}")
    public ResponseEntity<List<TeammateResponse>> getTeammatesByTenant(
            @PathVariable String tenantId,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) MembershipStatus status,
            @RequestParam(required = false) SeatType seatType,
            @RequestParam(required = false) String copilotAccess,
            @RequestParam(required = false) String alias,
            @RequestParam(required = false) String actorIds,
            @RequestParam(defaultValue = "10") int limit) {
        Set<String> requestedActors = actorIds == null || actorIds.isBlank()
                ? Set.of()
                : Arrays.stream(actorIds.split(","))
                        .map(String::trim)
                        .filter(value -> !value.isBlank())
                        .limit(100)
                        .collect(Collectors.toSet());
        List<TeammateResponse> teammates = memberService.getTeammatesByTenant(
                tenantId, query, status, seatType, copilotAccess, alias,
                Math.min(Math.max(limit, 1), 100), requestedActors);
        return ResponseEntity.ok(teammates);
    }

    @GetMapping("/tenant/{tenantId}/paged")
    public ResponseEntity<PagedTeammatesResponse> getTeammatesByTenantPaged(
            @PathVariable String tenantId,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) MembershipStatus status,
            @RequestParam(required = false) SeatType seatType,
            @RequestParam(required = false) String copilotAccess,
            @RequestParam(required = false) String teamInboxId,
            @RequestParam(defaultValue = "name") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int pageSize) {
        return ResponseEntity.ok(memberService.getTeammatesByTenantPaged(
                tenantId, query, status, seatType, copilotAccess, teamInboxId,
                sortBy, sortDir, page, pageSize));
    }

    @PatchMapping("/{memberId}/quick-update")
    public ResponseEntity<TeammateResponse> quickUpdateTeammate(
            @PathVariable String memberId,
            @RequestHeader(value = "X-User-Id", required = false) String callerId,
            @RequestBody QuickUpdateTeammateRequest request) {
        return ResponseEntity.ok(memberService.quickUpdateTeammate(memberId, callerId, request));
    }

    @PatchMapping("/{memberId}/permissions")
    public ResponseEntity<TenantMember> updatePermissions(
            @PathVariable String memberId,
            @RequestHeader(value = "X-User-Id", required = false) String callerId,
            @RequestBody UpdateMemberPermissionsRequest request) {
        TenantMember updatedMember = memberService.updateMemberPermissions(memberId, callerId, request);
        return ResponseEntity.ok(updatedMember);
    }

    @PutMapping("/{memberId}/inboxes")
    public ResponseEntity<TeammateResponse> syncMemberInboxes(
            @PathVariable String memberId,
            @RequestHeader(value = "X-User-Id", required = false) String callerId,
            @RequestBody SyncMemberInboxesRequest request) {
        return ResponseEntity.ok(memberService.syncMemberInboxes(memberId, callerId, request.getInboxIds()));
    }

    @DeleteMapping("/{memberId}")
    public ResponseEntity<Void> removeMember(
            @PathVariable String memberId,
            @RequestHeader(value = "X-User-Id", required = false) String callerId) {
        memberService.removeMember(memberId, callerId);
        return ResponseEntity.noContent().build();
    }

    // Endpoint gọi bởi API Gateway khi Cache Miss để lấy permissions từ DB và nạp
    // vào Redis
    @GetMapping("/permissions/user")
    public ResponseEntity<String> getMemberPermissionsJson(
            @RequestParam String tenantId,
            @RequestParam String userId) {
        String jsonPermissions = memberService.getMemberPermissionsJson(tenantId, userId);
        return ResponseEntity.ok(jsonPermissions);
    }
}
