package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.controller.CopilotTicketController.AssignedTicket;
import iuh.fit.conversationservice.controller.CopilotTicketController.AssignedTickets;
import iuh.fit.conversationservice.controller.CopilotTicketController.Details;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;

@Repository
@RequiredArgsConstructor
public class CopilotTicketQueryRepository {
    private final JdbcTemplate jdbc;

    public enum LookupState {
        NOT_FOUND,
        NO_TICKET,
        FOUND
    }

    public record TicketDetailsLookup(LookupState state, Details details) {
        public static TicketDetailsLookup notFound() {
            return new TicketDetailsLookup(LookupState.NOT_FOUND, null);
        }

        public static TicketDetailsLookup noTicket() {
            return new TicketDetailsLookup(LookupState.NO_TICKET, null);
        }

        public static TicketDetailsLookup found(Details details) {
            return new TicketDetailsLookup(LookupState.FOUND, details);
        }
    }

    public AssignedTickets findMyAssignedTickets(String tenantId, String memberId, String userId) {
        return jdbc.query("""
            SELECT t.number, t.title, t.status, t.priority, t.conversation_id, c.channel_type, count(*) OVER () AS total
            FROM tickets t
            JOIN conversations c ON c.id = t.conversation_id AND c.tenant_id = t.tenant_id
            WHERE c.tenant_id = ?
              AND c.assigned_agent_id IN (?, ?)
              AND t.status <> 'RESOLVED'
            ORDER BY t.updated_at DESC NULLS LAST, t.number DESC
            LIMIT 5
            """, rs -> {
            long total = 0;
            var items = new ArrayList<AssignedTicket>();
            while (rs.next()) {
                total = rs.getLong("total");
                items.add(new AssignedTicket(
                        rs.getLong("number"),
                        rs.getString("title"),
                        rs.getString("status"),
                        rs.getString("priority"),
                        rs.getString("conversation_id"),
                        rs.getString("channel_type")
                ));
            }
            return new AssignedTickets(total, items);
        }, tenantId, memberId, userId);
    }

    /**
     * Checks viewer visibility and selects the ticket in one snapshot.
     * Never interprets a caller-supplied conversation id as evidence of URL-based access.
     */
    public TicketDetailsLookup findConversationTicketDetails(
            String tenantId,
            String conversationId,
            String memberId,
            String userId,
            String scope
    ) {
        return jdbc.query("""
            SELECT t.id, t.number, t.status, t.priority, c.assigned_agent_id
            FROM conversations c
            LEFT JOIN tickets t ON t.tenant_id = c.tenant_id AND t.conversation_id = c.id
            WHERE c.tenant_id = ? AND c.id = ? AND (
              ? = 'ALL_CONVERSATIONS'
              OR (? = 'ASSIGNED_TO_THEM_ONLY' AND c.assigned_agent_id IN (?, ?))
              OR (? = 'ASSIGNED_TO_THEIR_TEAMS_ONLY' AND (c.assigned_agent_id IN (?, ?) OR EXISTS (
                SELECT 1 FROM team_inbox_members m
                WHERE m.tenant_id = c.tenant_id AND m.inbox_id = c.inbox_id AND m.member_id = ?)))
              OR (? = 'MENTIONS_OR_URL_ONLY' AND EXISTS (
                SELECT 1 FROM conversation_mentions m
                WHERE m.tenant_id = c.tenant_id AND m.conversation_id = c.id AND m.is_internal = true
                  AND m.mentioned_agent_id IN (?, ?))))
            """, rs -> {
            if (!rs.next()) {
                return TicketDetailsLookup.notFound();
            }
            if (rs.getObject("number") == null) {
                return TicketDetailsLookup.noTicket();
            }
            return TicketDetailsLookup.found(new Details(
                    rs.getString("id"),
                    rs.getLong("number"),
                    rs.getString("status"),
                    rs.getString("priority"),
                    rs.getString("assigned_agent_id")
            ));
        }, tenantId, conversationId, scope, scope, memberId, userId, scope, memberId, userId, memberId, scope, memberId, userId);
    }
}

