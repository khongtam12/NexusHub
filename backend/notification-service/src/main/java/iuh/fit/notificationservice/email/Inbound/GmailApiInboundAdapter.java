package iuh.fit.notificationservice.email.Inbound;

import iuh.fit.notificationservice.config.MailOAuthProperties;
import iuh.fit.notificationservice.dto.event.EmailAttachmentDto;
import iuh.fit.notificationservice.dto.event.EmailInboundEvent;
import iuh.fit.notificationservice.dto.response.GoogleTokenResponse;
import iuh.fit.notificationservice.email.GmailApiClient;
import iuh.fit.notificationservice.exception.GmailApiException;
import iuh.fit.notificationservice.email.GmailAttachmentProcessor;
import iuh.fit.notificationservice.email.dto.*;
import iuh.fit.notificationservice.email.filter.EmailFilterDecision;
import iuh.fit.notificationservice.email.filter.EmailInboundFilter;
import iuh.fit.notificationservice.model.GmailMessageDedup;
import iuh.fit.notificationservice.model.MailboxConnection;
import iuh.fit.notificationservice.repository.GmailMessageDedupRepository;
import iuh.fit.notificationservice.repository.MailboxConnectionRepository;
import iuh.fit.notificationservice.service.EmailEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;

@Component
//@ConditionalOnProperty(name = "email.inbound.strategy", havingValue = "GMAIL_API")
@RequiredArgsConstructor
@Slf4j
public class GmailApiInboundAdapter implements MailboxInboundAdapter {

    private final MailboxConnectionRepository repository;
    private final GmailMessageDedupRepository dedupRepository;
    private final EmailEventPublisher publisher;
    private final GmailApiClient gmailApiClient;
    private final MailOAuthProperties mailOAuthProperties;
    private final GmailAttachmentProcessor attachmentProcessor;
    private final EmailInboundFilter emailInboundFilter;
    @Override
    public boolean supports(String provider) {
        return "GMAIL".equalsIgnoreCase(provider);
    }

    @Override
    public void sync(MailboxConnection connection) {
        if (connection == null || !supports(connection.getProvider())) {
            return;
        }
        if (!"CONNECTED".equalsIgnoreCase(connection.getStatus())) {
            return;
        }

        try {
            String accessToken = resolveAccessToken(connection);
            if (accessToken == null || accessToken.isBlank()) {
                log.warn("[GMAIL] Missing access token mailbox={}", connection.getMailboxEmail());
                return;
            }

            GmailProfileResponse profile = gmailApiClient.getProfile(accessToken);
            String currentHistoryId = profile.getHistoryId() != null ? String.valueOf(profile.getHistoryId()) : null;
            if (currentHistoryId == null || currentHistoryId.isBlank()) {
                log.warn("[GMAIL] No historyId for mailbox={}", connection.getMailboxEmail());
                return;
            }

            String lastCursor = connection.getLastSyncCursor();
            if (lastCursor == null || lastCursor.isBlank()) {
                connection.setLastSyncCursor(currentHistoryId);
                connection.setUpdatedAt(LocalDateTime.now());
                repository.save(connection);
                log.info("[GMAIL] Bootstrap cursor mailbox={} cursor={}",
                        connection.getMailboxEmail(), currentHistoryId);
                return;
            }

            GmailHistoryResponse history = gmailApiClient.getHistory(accessToken, lastCursor);
            if (history == null || history.getHistory() == null || history.getHistory().isEmpty()) {
                connection.setLastSyncCursor(currentHistoryId);
                connection.setUpdatedAt(LocalDateTime.now());
                repository.save(connection);
                return;
            }

            int publishedCount = 0;
            for (GmailHistoryRecord record : history.getHistory()) {
                if (record == null || record.getMessagesAdded() == null) {
                    continue;
                }

                for (GmailHistoryMessageAdded added : record.getMessagesAdded()) {
                    if (added == null || added.getMessage() == null || added.getMessage().getId() == null) {
                        continue;
                    }

                    if (publishIfNew(accessToken, connection, added.getMessage().getId())) {
                        publishedCount++;
                    }
                }
            }

            String nextCursor = history.getHistoryId() != null ? history.getHistoryId() : currentHistoryId;
            connection.setLastSyncCursor(nextCursor);
            connection.setUpdatedAt(LocalDateTime.now());
            repository.save(connection);

            log.info("[GMAIL] Sync done mailbox={}, published={}, nextCursor={}",
                    connection.getMailboxEmail(), publishedCount, nextCursor);
        } catch (Exception ex) {
            if (isHistoryExpired(ex)) {
                connection.setLastSyncCursor(null);
                connection.setUpdatedAt(LocalDateTime.now());
                repository.save(connection);
                log.warn("[GMAIL] History expired. Cursor reset mailbox={}", connection.getMailboxEmail());
                return;
            }

            log.error("[GMAIL] Sync failed mailbox={}: {}", connection.getMailboxEmail(), ex.getMessage(), ex);
        }
    }

    private boolean publishIfNew(String accessToken, MailboxConnection connection, String messageId) {
        GmailMessageResponse message = gmailApiClient.getMessage(accessToken, messageId);
        EmailInboundEvent event =
                buildInboundEvent(connection, message, accessToken);

        String dedupId = connection.getTenantId() + ":" + connection.getMailboxEmail() + ":" + messageId;

        try {
            dedupRepository.insert(GmailMessageDedup.builder()
                    .id(dedupId)
                    .tenantId(connection.getTenantId())
                    .mailboxEmail(connection.getMailboxEmail())
                    .messageId(messageId)
                    .createdAt(LocalDateTime.now())
                    .build());
        } catch (DuplicateKeyException duplicateKeyException) {
            log.debug("[GMAIL] Skip duplicated message mailbox={} messageId={}",
                    connection.getMailboxEmail(), messageId);
            return false;
        }

        EmailFilterDecision decision = emailInboundFilter.decide(
                name -> blankToNull(extractHeader(message, name)), event);
        if (decision != EmailFilterDecision.PROCESS) {
            log.info("[GMAIL] Ignored email reason={} mailbox={} from={} subject={}",
                    decision, connection.getMailboxEmail(), event.getFromAddress(), event.getSubject());
            return false;
        }

        publisher.publishInboundEvent(event);
        return true;
    }

    private EmailInboundEvent buildInboundEvent(
            MailboxConnection connection,
            GmailMessageResponse message,
            String accessToken
    ) {
        String fromRaw = extractHeader(message, "From");

        String subject = firstNonBlank(
                extractHeader(message, "Subject"),
                message.getSnippet()
        );

        String htmlBody = extractHtmlBody(message);
        // Do not put HTML into textBody. The conversation/message services use
        // these fields separately when rendering the email in the inbox.
        String textBody = firstNonBlank(
                extractTextBody(message),
                firstNonBlank(htmlToPlainText(htmlBody), message.getSnippet())
        );

        Instant receivedAt =
                parseReceivedAt(message.getInternalDate());

        List<EmailAttachmentDto> attachments =
                attachmentProcessor.extractAndUpload(
                        accessToken,
                        message,
                        connection.getTenantId()
                );
        String rfcMessageId = firstNonBlank(extractHeader(message, "Message-ID"), message.getId());
        String inReplyTo = extractHeader(message, "In-Reply-To");
        String references = extractHeader(message, "References");

        return EmailInboundEvent.builder()
                .provider("GMAIL")
                .tenantId(connection.getTenantId())
                .channelId(connection.getChannelId())
                .mailboxConnectionId(connection.getId())
                .mailboxEmail(connection.getMailboxEmail())
                .from(fromRaw)
                .fromAddress(extractEmail(fromRaw))
                .to(firstNonBlank(
                        extractHeader(message, "To"),
                        connection.getMailboxEmail()
                ))
                .subject(subject)
                .textBody(textBody)
                .htmlBody(htmlBody)
              .messageId(rfcMessageId)
              .inReplyTo(inReplyTo)
              .references(references)
              .threadId(message.getThreadId())
                .receivedAt(receivedAt)
                .attachments(attachments)
                .adapterSource("GMAIL_API")
                .build();
    }

    private String resolveAccessToken(MailboxConnection connection) {
        String accessToken = decryptOrPassThrough(connection.getEncryptedAccessToken());
        String refreshToken = decryptOrPassThrough(connection.getEncryptedRefreshToken());

        if (accessToken == null || accessToken.isBlank()) {
            return null;
        }

        if (connection.getTokenExpiresAt() == null || connection.getTokenExpiresAt().isBefore(LocalDateTime.now().plusMinutes(2))) {
            if (refreshToken == null || refreshToken.isBlank()) {
                return accessToken;
            }

            GoogleTokenResponse refreshed = gmailApiClient.refreshAccessToken(
                    mailOAuthProperties.getGmail().getClientId(),
                    mailOAuthProperties.getGmail().getClientSecret(),
                    refreshToken
            );

            connection.setEncryptedAccessToken(encryptOrPassThrough(refreshed.getAccessToken()));
            if (refreshed.getRefreshToken() != null && !refreshed.getRefreshToken().isBlank()) {
                connection.setEncryptedRefreshToken(encryptOrPassThrough(refreshed.getRefreshToken()));
            }
            Long expiresIn = refreshed.getExpiresIn() != null ? refreshed.getExpiresIn() : 3600L;
            connection.setTokenExpiresAt(LocalDateTime.now().plusSeconds(expiresIn));
            connection.setUpdatedAt(LocalDateTime.now());
            repository.save(connection);

            return refreshed.getAccessToken();
        }

        return accessToken;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private String extractHeader(GmailMessageResponse message, String headerName) {
        if (message == null || message.getPayload() == null || message.getPayload().getHeaders() == null) {
            return "";
        }

        return message.getPayload().getHeaders().stream()
                .filter(header -> headerName.equalsIgnoreCase(header.getName()))
                .map(GmailMessageResponse.Header::getValue)
                .findFirst()
                .orElse("");
    }

    private String extractTextBody(GmailMessageResponse message) {
        if (message == null || message.getPayload() == null) {
            return "";
        }

        String body = extractBodyByMimeType(message.getPayload(), "text/plain");
        return body == null ? "" : body;
    }

    private String htmlToPlainText(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }

        return html
                .replaceAll("(?i)<br\\s*/?>", "\\n")
                .replaceAll("(?i)</p\\s*>", "\\n")
                .replaceAll("<[^>]+>", " ")
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\n{3,}", "\\n\\n")
                .trim();
    }

    private String extractHtmlBody(GmailMessageResponse message) {
        if (message == null || message.getPayload() == null) {
            return "";
        }
        String body = extractBodyByMimeType(message.getPayload(), "text/html");
        return body == null ? "" : body;
    }

    private String extractBodyByMimeType(GmailMessageResponse.Payload payload, String mimeType) {
        if (payload == null) {
            return "";
        }

        if (payload.getMimeType() != null && payload.getMimeType().toLowerCase().startsWith(mimeType)) {
            String decoded = decodeBase64Url(payload.getBody() != null ? payload.getBody().getData() : null);
            if (decoded != null && !decoded.isBlank()) {
                return decoded;
            }
        }

        if (payload.getParts() != null) {
            for (GmailMessageResponse.Part part : payload.getParts()) {
                String extracted = extractBodyByMimeType(part, mimeType);
                if (extracted != null && !extracted.isBlank()) {
                    return extracted;
                }
            }
        }

        return "";
    }

    private String extractBodyByMimeType(GmailMessageResponse.Part part, String mimeType) {
        if (part == null) {
            return "";
        }

        if (part.getMimeType() != null && part.getMimeType().toLowerCase().startsWith(mimeType)) {
            String decoded = decodeBase64Url(part.getBody() != null ? part.getBody().getData() : null);
            if (decoded != null && !decoded.isBlank()) {
                return decoded;
            }
        }

        if (part.getParts() != null) {
            for (GmailMessageResponse.Part nested : part.getParts()) {
                String extracted = extractBodyByMimeType(nested, mimeType);
                if (extracted != null && !extracted.isBlank()) {
                    return extracted;
                }
            }
        }

        return "";
    }

    private String decodeBase64Url(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }

        try {
            return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return value;
        }
    }

    private Instant parseReceivedAt(String internalDate) {
        try {
            if (internalDate == null || internalDate.isBlank()) {
                return Instant.now();
            }
            return Instant.ofEpochMilli(Long.parseLong(internalDate));
        } catch (Exception ex) {
            return Instant.now();
        }
    }

    private String extractEmail(String raw) {
        if (raw == null) {
            return "";
        }

        int start = raw.indexOf('<');
        int end = raw.indexOf('>');
        if (start >= 0 && end > start) {
            return raw.substring(start + 1, end).trim();
        }
        return raw.trim();
    }

    private String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a;
        }
        return b == null ? "" : b;
    }

    private String encryptOrPassThrough(String value) {
        return value;
    }

    private String decryptOrPassThrough(String value) {
        return value;
    }

    private boolean isHistoryExpired(Exception ex) {
        if (ex instanceof GmailApiException gmailApiException) {
            return gmailApiException.getStatusCode() == 404 || gmailApiException.getStatusCode() == 400;
        }

        Throwable cause = ex.getCause();
        if (cause instanceof GmailApiException gmailApiException) {
            return gmailApiException.getStatusCode() == 404 || gmailApiException.getStatusCode() == 400;
        }

        String message = ex.getMessage();
        return message != null
                && (message.contains("historyId")
                || message.contains("History")
                || message.contains("404")
                || message.contains("400"));
    }

}
