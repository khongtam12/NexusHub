package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.common.EmailTemplateAttachmentDto;
import iuh.fit.conversationservice.dto.request.EmailReplyAttachment;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Which stored files an email reply or template may reference once attachments live in the private bucket.
 * <p>
 * The browser names files by storage key, and notification-service attaches whatever key the event carries.
 * storage-service already refuses keys of another workspace; this class also keeps an agent from attaching
 * a customer's inbound file (or another conversation's reply file) that they may not be allowed to see:
 * <ul>
 *   <li>replies: files the dashboard uploaded for a reply ({@code email/outbound/v2/{tenant}/}) or template
 *       files ({@code email/templates/v2/{tenant}/}), which every member can see anyway;</li>
 *   <li>templates: template files, plus attachments the template already had (saved before the switch).</li>
 * </ul>
 * With the flag off nothing changes, because the legacy upload flow is still the only way to add files.
 */
@Component
public class EmailAttachmentKeyPolicy {

    private static final String NAME = "/[0-9a-f-]{36}_[A-Za-z0-9_.-]{1,100}";

    private final boolean enabled;

    public EmailAttachmentKeyPolicy(@Value("${chat.private-attachments.enabled:false}") boolean enabled) {
        this.enabled = enabled;
    }

    public List<EmailReplyAttachment> replyAttachments(String tenantId, List<EmailReplyAttachment> attachments) {
        if (!enabled || attachments == null) {
            return attachments;
        }
        Pattern allowed = area(tenantId, "(?:outbound|templates)");
        for (EmailReplyAttachment attachment : attachments) {
            if (attachment == null || attachment.getStorageKey() == null
                    || !allowed.matcher(attachment.getStorageKey()).matches()) {
                throw new IllegalArgumentException("Email attachment does not belong to this workspace");
            }
        }
        return attachments;
    }

    public List<EmailTemplateAttachmentDto> templateAttachments(String tenantId,
                                                                List<EmailTemplateAttachmentDto> requested,
                                                                Collection<EmailTemplateAttachmentDto> existing) {
        if (requested == null) {
            return List.of();
        }
        if (!enabled) {
            return requested;
        }
        Pattern allowed = area(tenantId, "templates");
        Set<String> kept = existing == null ? Set.of() : existing.stream()
                .filter(Objects::nonNull).map(EmailTemplateAttachmentDto::getStorageKey).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        for (EmailTemplateAttachmentDto attachment : requested) {
            String key = attachment == null ? null : attachment.getStorageKey();
            if (key == null) {
                throw new IllegalArgumentException("Template attachment is missing its storage key");
            }
            if (allowed.matcher(key).matches()) {
                // Private files have no permanent URL; the editor asks storage-service for a short-lived link.
                attachment.setFileUrl(null);
            } else if (!kept.contains(key)) {
                throw new IllegalArgumentException("Template attachment does not belong to this workspace");
            }
        }
        return requested;
    }

    private static Pattern area(String tenantId, String areaPattern) {
        if (tenantId == null || !tenantId.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("Workspace is required for email attachments");
        }
        return Pattern.compile("email/" + areaPattern + "/v2/" + Pattern.quote(tenantId) + NAME);
    }
}
