package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.service.ConversationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** Service-to-service route; not part of the public gateway API. */
@RestController
@RequiredArgsConstructor
public class InternalAiHandoffController {
    private final ConversationService conversationService;

    public record HandoffRequest(String reason) {}
    public record HandoffResponse(boolean accepted) {}

    @PostMapping("/internal/fin/conversations/{id}/handoff")
    public HandoffResponse handoff(@PathVariable String id, @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody HandoffRequest request) {
        return new HandoffResponse(conversationService.recordAiHandoff(tenantId, id, request.reason()));
    }
}
