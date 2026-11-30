package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.service.access.ConversationVisibility;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

/** Private service-network endpoint; intentionally outside the API Gateway routes. */
@RestController
@RequiredArgsConstructor
public class InternalConversationVisibilityController {
    private final ConversationVisibility visibility;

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
}
