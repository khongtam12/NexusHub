package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.service.access.MemberPermissionResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.util.Set;

/** Staff-only projection. Identity headers are supplied by the authenticated gateway. */
@RestController
@RequiredArgsConstructor
public class CopilotTicketController {
    private final MemberPermissionResolver members;
    private final JdbcTemplate jdbc;

    public record Details(long number, String status, String priority, String assigneeId) {}

    @GetMapping("/api/v1/conversations/{conversation}/copilot/ticket-details")
    public ResponseEntity<Details> read(@RequestHeader("X-Tenant-Id") String tenant,
            @RequestHeader("X-User-Id") String user, @PathVariable String conversation) {
        var member = members.resolveActive(tenant, user).orElse(null);
        if (member == null) return ResponseEntity.status(403).build();
        var permissions = member.permissions();
        if (!Set.of("ALL", "INCLUDED_USAGE", "UNLIMITED_USAGE").contains(
                permissions.path("copilot").path("access").asText("")))
            return ResponseEntity.status(403).build();
        String scope = permissions.path("conversation_access").path("access").asText("");
        // Check the viewer and select the ticket in one snapshot. Never interpret a
        // caller-supplied conversation id as evidence of URL-based access.
        return jdbc.query("""
            SELECT t.number,t.status,t.priority,c.assigned_agent_id
            FROM conversations c LEFT JOIN tickets t ON t.tenant_id=c.tenant_id AND t.conversation_id=c.id
            WHERE c.tenant_id=? AND c.id=? AND (
              ?='ALL_CONVERSATIONS'
              OR (?='ASSIGNED_TO_THEM_ONLY' AND c.assigned_agent_id IN (?,?))
              OR (?='ASSIGNED_TO_THEIR_TEAMS_ONLY' AND EXISTS (
                SELECT 1 FROM team_inbox_members m WHERE m.tenant_id=c.tenant_id AND m.inbox_id=c.inbox_id AND m.member_id=?))
              OR (?='MENTIONS_OR_URL_ONLY' AND EXISTS (
                SELECT 1 FROM conversation_mentions m WHERE m.tenant_id=c.tenant_id AND m.conversation_id=c.id AND m.mentioned_agent_id IN (?,?))))
            """, rs -> {
                if (!rs.next()) return ResponseEntity.notFound().build();
                if (rs.getObject("number") == null) return ResponseEntity.noContent().build();
                return ResponseEntity.ok(new Details(rs.getLong("number"), rs.getString("status"),
                        rs.getString("priority"), rs.getString("assigned_agent_id")));
            }, tenant, conversation, scope, scope, member.memberId(), user, scope, member.memberId(), scope, member.memberId(), user);
    }
}
