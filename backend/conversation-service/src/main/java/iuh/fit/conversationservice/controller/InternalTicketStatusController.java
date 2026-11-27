package iuh.fit.conversationservice.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** Service-to-service only. Never expose the staff ticket DTO to customer tools. */
@RestController
public class InternalTicketStatusController {
    private final JdbcTemplate jdbc;
    private final String secret;

    public InternalTicketStatusController(JdbcTemplate jdbc, @Value("${FIN_TICKET_READ_SECRET:}") String secret) {
        this.jdbc = jdbc;
        this.secret = secret;
    }

    public record Status(long ticketNumber, String status, Instant updatedAt) {}

    @GetMapping("/internal/fin/current-ticket")
    public ResponseEntity<Status> read(@RequestHeader(value="X-Fin-Read-Key", defaultValue="") String key,
            @RequestParam String tenant, @RequestParam String conversation, @RequestParam String contact) {
        if (secret.isBlank() || !MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8),
                key.getBytes(StandardCharsets.UTF_8))) return ResponseEntity.status(403).build();
        // One snapshot: no matching owner => 404; verified owner without a ticket => 204.
        return jdbc.query("""
            SELECT t.number, t.status, coalesce(t.updated_at,t.created_at) AS updated
            FROM conversations c LEFT JOIN tickets t ON t.conversation_id=c.id AND t.tenant_id=c.tenant_id
            WHERE c.tenant_id=? AND c.id=? AND c.contact_id=?
            """, rs -> {
                if (!rs.next()) return ResponseEntity.notFound().build();
                if (rs.getObject("number") == null) return ResponseEntity.noContent().build();
                return ResponseEntity.ok(new Status(rs.getLong("number"), rs.getString("status"),
                        rs.getTimestamp("updated").toInstant()));
            }, tenant, conversation, contact);
    }
}
