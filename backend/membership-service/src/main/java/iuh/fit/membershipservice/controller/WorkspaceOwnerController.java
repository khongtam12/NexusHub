package iuh.fit.membershipservice.controller;

import iuh.fit.membershipservice.dto.request.OwnerTargetRequest;
import iuh.fit.membershipservice.dto.response.OwnerEventResponse;
import iuh.fit.membershipservice.dto.response.WorkspaceOwnerResponse;
import iuh.fit.membershipservice.service.WorkspaceOwnerService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/member/tenant/{tenantId}/owners")
@RequiredArgsConstructor
public class WorkspaceOwnerController {

    private static final String USER_HEADER = "X-User-Id";

    private final WorkspaceOwnerService workspaceOwnerService;

    @GetMapping
    public ResponseEntity<List<WorkspaceOwnerResponse>> listOwners(
            @PathVariable String tenantId,
            @RequestHeader(value = USER_HEADER, required = false) String callerId) {
        return ResponseEntity.ok(workspaceOwnerService.listOwners(tenantId, callerId));
    }

    @GetMapping("/history")
    public ResponseEntity<List<OwnerEventResponse>> listHistory(
            @PathVariable String tenantId,
            @RequestHeader(value = USER_HEADER, required = false) String callerId) {
        return ResponseEntity.ok(workspaceOwnerService.listHistory(tenantId, callerId));
    }

    @PostMapping
    public ResponseEntity<WorkspaceOwnerResponse> addOwner(
            @PathVariable String tenantId,
            @RequestHeader(value = USER_HEADER, required = false) String callerId,
            @RequestBody OwnerTargetRequest request) {
        return ResponseEntity.ok(workspaceOwnerService.addOwner(tenantId, callerId, request.memberId()));
    }

    @PostMapping("/transfer")
    public ResponseEntity<WorkspaceOwnerResponse> transferOwnership(
            @PathVariable String tenantId,
            @RequestHeader(value = USER_HEADER, required = false) String callerId,
            @RequestBody OwnerTargetRequest request) {
        return ResponseEntity.ok(workspaceOwnerService.transferOwnership(tenantId, callerId, request.memberId()));
    }

    @DeleteMapping("/{memberId}")
    public ResponseEntity<Void> removeOwner(
            @PathVariable String tenantId,
            @PathVariable String memberId,
            @RequestHeader(value = USER_HEADER, required = false) String callerId) {
        workspaceOwnerService.removeOwner(tenantId, callerId, memberId);
        return ResponseEntity.noContent().build();
    }
}
