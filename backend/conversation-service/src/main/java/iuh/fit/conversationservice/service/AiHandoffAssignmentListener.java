package iuh.fit.conversationservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class AiHandoffAssignmentListener {
    public record Requested(String tenantId, String conversationId, String inboxId, String handoffToken) {}

    private final ConversationService conversationService;

    @TransactionalEventListener
    public void afterHandoff(Requested request) {
        try {
            conversationService.assignAiHandoffIfPending(request);
        } catch (RuntimeException e) {
            // Handoff has already committed. A failed assignment leaves it in the inbox queue.
            log.warn("ai_handoff_assignment outcome=failed tenantId={} conversationId={} inboxId={}",
                    request.tenantId(), request.conversationId(), request.inboxId(), e);
        }
    }
}
