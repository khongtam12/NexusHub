package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.service.CopilotTicketService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Staff-only projection. Identity headers are supplied by the authenticated
 * gateway.
 */
@RestController
@RequiredArgsConstructor
public class CopilotTicketController {
    private final CopilotTicketService copilotTicketService;

    public record Details(String id, long number, String status, String priority, String assigneeId) {
    }

    public record AssignedTicket(
            long number,
            String title,
            String status,
            String priority,
            String conversationId,
            String channelType) {
    }

    public record AssignedTickets(long totalCount, List<AssignedTicket> items) {
    }

    @GetMapping("/api/v1/conversations/copilot/my-assigned-tickets")
    public ResponseEntity<AssignedTickets> mine(
            @RequestHeader("X-Tenant-Id") String tenant,
            @RequestHeader("X-User-Id") String user) {
        return copilotTicketService.getMyAssignedTickets(tenant, user)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(403).build());
    }

    @GetMapping("/api/v1/conversations/{conversation}/copilot/ticket-details")
    public ResponseEntity<Details> read(
            @RequestHeader("X-Tenant-Id") String tenant,
            @RequestHeader("X-User-Id") String user,
            @PathVariable String conversation) {
        var outcome = copilotTicketService.getConversationTicketDetails(tenant, user, conversation);
        return switch (outcome.status()) {
            case OK -> ResponseEntity.ok(outcome.details());
            case NO_CONTENT -> ResponseEntity.noContent().build();
            case FORBIDDEN -> ResponseEntity.status(403).build();
            case NOT_FOUND -> ResponseEntity.notFound().build();
        };
    }
}
