package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.service.access.ConversationVisibility;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import java.util.Set;

/** Private service-network endpoint; intentionally outside the API Gateway routes. */
@RestController
@RequiredArgsConstructor
public class InternalConversationVisibilityController {
    private static final Set<String> COPILOT_ACCESS = Set.of("ALL", "INCLUDED_USAGE", "UNLIMITED_USAGE");
    private final ConversationVisibility visibility;

    public record CopilotContext(String status, String channel, boolean crmAllowed, String contactId) {}

    @GetMapping("/internal/conversation-visibility/{id}")
    public ResponseEntity<Void> check(@PathVariable String id, @RequestHeader("X-Tenant-Id") String tenant,
                                      @RequestHeader("X-User-Id") String user) {
        visibility.requireVisible(tenant, user, id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/internal/conversation-visibility/{id}/reply")
    public Map<String, String> checkReply(@PathVariable String id, @RequestHeader("X-Tenant-Id") String tenant,
                                         @RequestHeader("X-User-Id") String user) {
        return Map.of("memberId", visibility.requireReplyMember(tenant, user, id));
    }

    @GetMapping("/internal/copilot/conversations/{id}/context")
    public CopilotContext copilotContext(@PathVariable String id, @RequestHeader("X-Tenant-Id") String tenant,
                                         @RequestHeader("X-User-Id") String user) {
        var viewer = visibility.viewer(tenant, user);
        var member = viewer.member();
        var inboxAccess = member.permissions().path("inbox").path("access").asText("");
        if ("NONE".equalsIgnoreCase(inboxAccess) || "OFF".equalsIgnoreCase(inboxAccess)
                || !COPILOT_ACCESS.contains(member.permissions().path("copilot").path("access").asText(""))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        var conversation = visibility.requireVisibleConversation(viewer, id);
        boolean crmAllowed = member.allows("data_security", "data:access_lists");
        return new CopilotContext(conversation.getStatus() == null ? null : conversation.getStatus().name(),
                conversation.getChannelType(), crmAllowed, crmAllowed ? conversation.getContactId() : null);
    }
}
