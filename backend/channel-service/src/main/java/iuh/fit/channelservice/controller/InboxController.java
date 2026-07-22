package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.request.AssignMemberRequest;
import iuh.fit.channelservice.dto.request.CreateInboxRequest;
import iuh.fit.channelservice.dto.request.MapChannelRequest;
import iuh.fit.channelservice.dto.response.InboxMemberResponse;
import iuh.fit.channelservice.dto.response.InboxResponse;
import iuh.fit.channelservice.service.InboxService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inboxes")
@RequiredArgsConstructor
public class InboxController {

    private final InboxService inboxService;

    @PostMapping
    public ResponseEntity<InboxResponse> createInbox(@RequestBody CreateInboxRequest request) {
        InboxResponse response = inboxService.createInbox(request);
        return new ResponseEntity<>(response, HttpStatus.CREATED);
    }

    @GetMapping("/tenant/{tenantId}")
    public ResponseEntity<List<InboxResponse>> getInboxesByTenant(@PathVariable String tenantId) {
        List<InboxResponse> response = inboxService.getInboxesByTenant(tenantId);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<InboxResponse> getInboxById(@PathVariable String id) {
        return inboxService.getInboxById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}")
    public ResponseEntity<InboxResponse> updateInbox(@PathVariable String id, @RequestBody CreateInboxRequest request) {
        try {
            InboxResponse response = inboxService.updateInbox(id, request);
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> archiveInbox(@PathVariable String id) {
        try {
            inboxService.archiveInbox(id);
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/{id}/members")
    public ResponseEntity<InboxMemberResponse> assignMember(
            @PathVariable String id,
            @RequestParam String tenantId,
            @RequestBody AssignMemberRequest request) {
        InboxMemberResponse response = inboxService.assignMember(id, tenantId, request);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}/members/{memberId}")
    public ResponseEntity<Void> removeMember(@PathVariable String id, @PathVariable String memberId) {
        inboxService.removeMember(id, memberId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/members")
    public ResponseEntity<List<InboxMemberResponse>> getInboxMembers(@PathVariable String id) {
        List<InboxMemberResponse> response = inboxService.getInboxMembers(id);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/channels")
    public ResponseEntity<Void> mapChannel(
            @PathVariable String id,
            @RequestParam String tenantId,
            @RequestBody MapChannelRequest request) {
        inboxService.mapChannel(id, tenantId, request);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{id}/channels/{channelId}")
    public ResponseEntity<Void> unmapChannel(@PathVariable String id, @PathVariable String channelId) {
        inboxService.unmapChannel(id, channelId);
        return ResponseEntity.noContent().build();
    }
}
