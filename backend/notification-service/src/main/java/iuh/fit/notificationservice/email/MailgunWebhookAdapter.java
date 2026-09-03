package iuh.fit.notificationservice.email;

import iuh.fit.notificationservice.dto.event.EmailInboundEvent;
import iuh.fit.notificationservice.service.EmailEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

/**
 * Khi có domain thật:
 * 1. email.inbound.strategy=MAILGUN
 * 2. email.mailgun.signing-key=key-xxxx
 * 3. Mailgun Inbound Route → forward(https://your-api/api/v1/email/inbound/mailgun)
 * IMAP adapter tự tắt, Mailgun tự bật. Zero code change ở business logic.
 */
@Component
@ConditionalOnProperty(name = "email.inbound.strategy", havingValue = "MAILGUN")
@RestController @RequiredArgsConstructor @Slf4j
public class MailgunWebhookAdapter implements IEmailInboundPort {

    private final EmailEventPublisher publisher;

    @Value("${email.mailgun.signing-key:}") private String signingKey;

    @Override public String getAdapterName() { return "MAILGUN"; }

    @PostMapping("/api/v1/email/inbound/mailgun")
    public ResponseEntity<String> handle(
            @RequestParam String timestamp, @RequestParam String token, @RequestParam String signature,
            @RequestParam String from, @RequestParam String recipient, @RequestParam String subject,
            @RequestParam(value = "body-plain",    required = false) String bodyPlain,
            @RequestParam(value = "body-html",     required = false) String bodyHtml,
            @RequestParam(value = "Message-Id",    required = false) String messageId,
            @RequestParam(value = "In-Reply-To",   required = false) String inReplyTo,
            @RequestParam(value = "stripped-text", required = false) String stripped
    ) {
        if (!isValid(timestamp, token, signature)) {
            log.warn("[Mailgun] Invalid signature"); return ResponseEntity.status(401).body("Invalid");
        }
        publisher.publishInboundEvent(EmailInboundEvent.builder()
                .from(from).fromAddress(extractAddr(from)).to(recipient).subject(subject)
                .textBody(stripped != null ? stripped : bodyPlain).htmlBody(bodyHtml)
                .messageId(messageId).inReplyTo(inReplyTo)
                .receivedAt(Instant.ofEpochSecond(Long.parseLong(timestamp)))
                .adapterSource("MAILGUN").build());
        return ResponseEntity.ok("OK");
    }

    private boolean isValid(String ts, String token, String sig) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((ts + token).getBytes(StandardCharsets.UTF_8))).equals(sig);
        } catch (Exception e) { return false; }
    }

    private String extractAddr(String from) {
        if (from.contains("<") && from.contains(">"))
            return from.substring(from.indexOf('<') + 1, from.indexOf('>'));
        return from.trim();
    }
}
