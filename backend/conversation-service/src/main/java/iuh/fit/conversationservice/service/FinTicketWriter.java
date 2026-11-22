package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.FinActionReceipt;
import iuh.fit.conversationservice.model.FinActionReceiptId;
import iuh.fit.conversationservice.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Service
@RequiredArgsConstructor
public class FinTicketWriter {
    private final JdbcTemplate db;
    private final TicketCounterRepository counters;
    private final TicketRepository tickets;
    private final TicketTypeRepository types;
    private final FinTicketDefaultRepository defaults;
    private final FinActionReceiptRepository receipts;
    private final TicketFieldValidator fields;
    private final TicketPresenter presenter;

    public record Receipt(long ticketNumber, String status, boolean created) {}
    private static final String ACTION_TYPE = "CREATE_TICKET";

    // Length-prefixed UTF-8 fields: punctuation in a title cannot shift field boundaries.
    private static String requestHash(String tenant, String conversation, String contact, String title) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (String field : new String[]{"v1", ACTION_TYPE, tenant, conversation, "CUSTOMER", contact, title}) {
                byte[] bytes = field.getBytes(StandardCharsets.UTF_8);
                digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private String validateType(String tenant) {
        var finDefault = defaults.findByTenantIdForShare(tenant)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
        var type = types.findByIdAndTenantId(finDefault.getTypeId(), tenant)
                .filter(t -> t.isActive())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
        if (type.getFields().stream().anyMatch(f -> f.isRequired()))
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        fields.normalizeValues(type.getFields(), Map.of(), true);
        return type.getId();
    }

    private void lockScope(String tenant, String conversation, String contact) {
        if (db.queryForList("""
            select id from conversations where tenant_id=? and id=? and contact_id=?
            and status='BOT_HANDLED' and assigned_agent_id is null for no key update
            """, String.class, tenant, conversation, contact).isEmpty())
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    @Transactional
    public Optional<Receipt> ready(String tenant, String conversation, String contact) {
        lockScope(tenant, conversation, contact);
        validateType(tenant);
        return tickets.findByConversationId(conversation)
                .filter(t -> tenant.equals(t.getTenantId()))
                .map(t -> new Receipt(t.getNumber(), t.getStatus().name(), false));
    }

    @Transactional
    public Receipt create(String tenant, String conversation, String contact, UUID actionId, String title) {
        String normalizedTitle = title == null ? "" : title.strip();
        if (actionId == null || normalizedTitle.isEmpty() || normalizedTitle.length() > 200)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        lockScope(tenant, conversation, contact);
        String hash = requestHash(tenant, conversation, contact, normalizedTitle);
        // A conversation row lock alone cannot serialize reuse of an ID across two conversations.
        db.query("select pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return true; }, tenant + ":" + actionId);
        var prior = receipts.findById(new FinActionReceiptId(tenant, actionId));
        if (prior.isPresent()) {
            FinActionReceipt stored = prior.get();
            if (!ACTION_TYPE.equals(stored.getActionType()) || !hash.equals(stored.getRequestHash()))
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            Map<String, Object> body = stored.getResponseJson();
            long ticketNumber = ((Number) body.get("ticketNumber")).longValue();
            String status = String.valueOf(body.get("status"));
            boolean created = Boolean.TRUE.equals(body.get("created"));
            return new Receipt(ticketNumber, status, created);
        }
        var type = validateType(tenant);
        var existing = tickets.findByConversationId(conversation);
        boolean created = false;
        if (existing.isEmpty()) {
            var id = UUID.randomUUID().toString();
            created = db.update("""
                insert into tickets(id,tenant_id,conversation_id,number,type_id,title,status,priority,
                    field_values,source,created_at,updated_at)
                values (?,?,?,?,?,?,'SUBMITTED','NORMAL','{}'::jsonb,'FIN_AI',now(),now())
                on conflict (conversation_id) do nothing
                """,id,tenant,conversation,counters.nextNumber(tenant),type,normalizedTitle) == 1;
            existing = tickets.findByConversationId(conversation);
        }
        var ticket = existing.orElseThrow();
        if (!tenant.equals(ticket.getTenantId())) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var receipt = new Receipt(ticket.getNumber(),ticket.getStatus().name(),created);
        Map<String, Object> responseJson = new LinkedHashMap<>();
        responseJson.put("ticketNumber", receipt.ticketNumber());
        responseJson.put("status", receipt.status());
        responseJson.put("created", created);
        receipts.saveAndFlush(FinActionReceipt.builder()
                .tenantId(tenant)
                .actionId(actionId)
                .actionType(ACTION_TYPE)
                .requestHash(hash)
                .responseJson(responseJson)
                .build());
        if (created) presenter.publish(ticket);
        return receipt;
    }
}
