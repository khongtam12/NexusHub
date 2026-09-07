package iuh.fit.notificationservice.email;

import iuh.fit.notificationservice.dto.StorageUploadResult;
import iuh.fit.notificationservice.dto.event.EmailAttachmentDto;
import iuh.fit.notificationservice.dto.event.EmailInboundEvent;
import iuh.fit.notificationservice.service.EmailAttachmentProcessor;
import iuh.fit.notificationservice.service.EmailEventPublisher;
import iuh.fit.notificationservice.service.StorageUploadService;
import jakarta.mail.*;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.search.FlagTerm;
import jakarta.mail.search.SearchTerm;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.List;
import java.util.Properties;

@Component
@ConditionalOnProperty(
        name = "email.inbound.strategy",
        havingValue = "IMAP",
        matchIfMissing = true
)
@RequiredArgsConstructor
@Slf4j
public class ImapEmailInboundAdapter implements IEmailInboundPort {

    private final EmailEventPublisher publisher;
    private  final EmailAttachmentProcessor attachmentProcessor;
    private final StorageUploadService storageUploadService;

    @Value("${spring.mail.username}")
    private String username;

    @Value("${spring.mail.password}")
    private String password;

    @Value("${email.imap.host:imap.gmail.com}")
    private String imapHost;

    @Value("${email.imap.port:993}")
    private int imapPort;

    @Value("${email.imap.folder:INBOX}")
    private String folderName;

    @Override
    public String getAdapterName() {
        return "IMAP";
    }

    @Scheduled(fixedDelayString = "${email.imap.poll-interval-ms:30000}")
    public void pollUnseenEmails() {
        log.debug("[IMAP] Polling {} folder: {}...", imapHost, folderName);

        Store store = null;
        Folder folder = null;

        try {
            Session session = Session.getInstance(buildProps());
            store = session.getStore("imaps");
            store.connect(imapHost, imapPort, username, password);

            folder = store.getFolder(folderName);
            folder.open(Folder.READ_WRITE);

            SearchTerm unreadTerm = new FlagTerm(new Flags(Flags.Flag.SEEN), false);
            Message[] messages = folder.search(unreadTerm);

            log.info("[IMAP] Found {} unseen message(s) in folder '{}'", messages.length, folderName);

            for (Message msg : messages) {
                try {
                    EmailInboundEvent event = parseMessage(msg);

                    if (isIgnoredSpam(event.getFromAddress())) {
                        log.info("[IMAP] Ignored spam/social email from: {}", event.getFromAddress());

                        msg.setFlag(Flags.Flag.SEEN, true);
                        continue;
                    }


                    publisher.publishInboundEvent(event);


                    msg.setFlag(Flags.Flag.SEEN, true);

                    log.info("[IMAP] Successfully processed & published email: subject='{}'", msg.getSubject());

                } catch (Exception e) {
                    log.error("[IMAP] Skip message parse/publish error for subject='{}': {}",
                            msg.getSubject(), e.getMessage(), e);

                    try {
                        RawEmailArchive rawEmail = archiveRawEmail(msg);
                        log.warn("[IMAP] Archived failed raw email: storageKey={}, url={}",
                                rawEmail.storageKey(), rawEmail.url());
                    } catch (Exception archiveError) {
                        log.error("[IMAP] Failed to archive raw failed email: {}", archiveError.getMessage(), archiveError);
                    }

                    try {
                        msg.setFlag(Flags.Flag.SEEN, true);
                    } catch (Exception flagError) {
                        log.error("[IMAP] Failed to mark failed email as SEEN: {}", flagError.getMessage(), flagError);
                    }
                }
            }

        } catch (Exception e) {
            log.error("[IMAP] Poll failed: {}", e.getMessage(), e);
        } finally {
            try {
                if (folder != null && folder.isOpen()) {
                    folder.close(false);
                }
            } catch (Exception ignored) {}

            try {
                if (store != null && store.isConnected()) {
                    store.close();
                }
            } catch (Exception ignored) {}
        }
    }

    private boolean isIgnoredSpam(String fromAddress) {
        if (fromAddress == null || fromAddress.isBlank()) return true;
        String lower = fromAddress.toLowerCase();
        return lower.contains("facebookmail.com")
                || lower.contains("linkedin.com")
                || lower.contains("jobrobot")
                || lower.contains("noreply")
                || lower.contains("no-reply");
    }

    private EmailInboundEvent parseMessage(Message message) throws Exception {
        Address[] fromAddresses = message.getFrom();
        String fromRaw = extractName(fromAddresses);
        String fromAddr = extractEmail(fromAddresses);

        Address[] toAddresses = message.getRecipients(Message.RecipientType.TO);
        String toAddr = extractEmail(toAddresses);

        String[] messageIdHeader = message.getHeader("Message-ID");
        String messageId = messageIdHeader != null && messageIdHeader.length > 0 ? messageIdHeader[0].trim() : null;

        String[] inReplyToHeader = message.getHeader("In-Reply-To");
        String inReplyTo = inReplyToHeader != null && inReplyToHeader.length > 0 ? inReplyToHeader[0].trim() : null;

        String[] bodies = extractBodies(message.getContent(), message.getContentType());

        List<EmailAttachmentDto> attachments = attachmentProcessor.extractAndUpload(message);
//        System.out.println("Subject = " + message.getSubject());
        return EmailInboundEvent.builder()
                .from(fromRaw)
                .fromAddress(fromAddr)
                .to(toAddr)
                .subject(message.getSubject())
                .textBody(bodies[0])
                .htmlBody(bodies[1])
                .messageId(messageId)
                .inReplyTo(inReplyTo)
                .attachments(attachments)
                .receivedAt(message.getReceivedDate() != null ? message.getReceivedDate().toInstant() : Instant.now())
                .adapterSource("IMAP")
                .build();
    }
    private record RawEmailArchive(String storageKey, String url) {}

    private RawEmailArchive archiveRawEmail(Message message) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        message.writeTo(bos);

        String[] messageIdHeader = message.getHeader("Message-ID");
        String messageId = messageIdHeader != null && messageIdHeader.length > 0 ? messageIdHeader[0].trim() : "unknown";
        String safeFileName = messageId.replaceAll("[^a-zA-Z0-9._-]", "_") + ".eml";

        StorageUploadResult uploaded =
                storageUploadService.upload(bos.toByteArray(), safeFileName, "message/rfc822", "email-raw");

        return new RawEmailArchive(uploaded.getId(), uploaded.getUrl());
    }

    private String[] extractBodies(Object content, String contentType) throws Exception {
        String text = null, html = null;
        if (content instanceof String str) {
            if (contentType != null && contentType.toLowerCase().contains("html")) {
                html = str;
            } else {
                text = str;
            }
        } else if (content instanceof MimeMultipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart part = multipart.getBodyPart(i);
                String ct = part.getContentType().toLowerCase();
                if (ct.startsWith("text/plain") && text == null) {
                    text = (String) part.getContent();
                } else if (ct.startsWith("text/html") && html == null) {
                    html = (String) part.getContent();
                } else if (ct.startsWith("multipart/")) {
                    String[] nested = extractBodies(part.getContent(), ct);
                    if (nested[0] != null) text = nested[0];
                    if (nested[1] != null) html = nested[1];
                }
            }
        }
        return new String[]{text, html};
    }

    private String extractName(Address[] addresses) {
        if (addresses == null || addresses.length == 0) return "Unknown";
        try {
            if (addresses[0] instanceof InternetAddress internetAddress) {
                String personal = internetAddress.getPersonal();
                if (personal != null && !personal.isBlank()) {
                    return personal.trim().replaceAll("^\"|\"$", "");
                }
            }
            String raw = addresses[0].toString();
            if (raw.contains("<")) {
                String namePart = raw.substring(0, raw.indexOf('<')).trim();
                namePart = namePart.replaceAll("^\"|\"$", "").trim();
                if (!namePart.isBlank()) return namePart;
            }
            return extractEmail(addresses);
        } catch (Exception e) {
            return addresses[0].toString();
        }
    }

    private String extractEmail(Address[] addresses) {
        if (addresses == null || addresses.length == 0) return "";
        try {
            return ((InternetAddress) addresses[0]).getAddress();
        } catch (Exception e) {
            return addresses[0].toString();
        }
    }

    private Properties buildProps() {
        Properties props = new Properties();
        props.put("mail.store.protocol", "imaps");
        props.put("mail.imaps.host", imapHost);
        props.put("mail.imaps.port", String.valueOf(imapPort));
        props.put("mail.imaps.ssl.enable", "true");
        props.put("mail.imaps.connectiontimeout", "10000");
        props.put("mail.imaps.timeout", "10000");
        return props;
    }
}
