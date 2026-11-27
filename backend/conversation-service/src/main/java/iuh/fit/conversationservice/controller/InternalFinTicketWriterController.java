package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.service.FinTicketWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/internal/fin/tickets")
public class InternalFinTicketWriterController {
    private final FinTicketWriter writer;
    private final String key;

    public InternalFinTicketWriterController(FinTicketWriter writer, @Value("${FIN_TICKET_WRITE_SECRET:}") String key) {
        this.writer = writer;
        this.key = key;
    }

    private void authorize(String supplied) {
        if (key.isBlank() || !MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    public record Command(String tenant, String conversation, String contact, UUID actionId, String title) {
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Void> rejected(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).build();
    }

    @PostMapping("/ready")
    public ResponseEntity<FinTicketWriter.Receipt> ready(
            @RequestHeader(value = "X-Fin-Write-Key", defaultValue = "") String supplied, @RequestBody Command c) {
        authorize(supplied);
        return writer.ready(c.tenant(), c.conversation(), c.contact())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping
    public FinTicketWriter.Receipt create(@RequestHeader(value = "X-Fin-Write-Key", defaultValue = "") String supplied,
            @RequestBody Command c) {
        authorize(supplied);
        return writer.create(c.tenant(), c.conversation(), c.contact(), c.actionId(), c.title());
    }
}
