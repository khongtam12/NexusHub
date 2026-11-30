package iuh.fit.channelservice.service;

import feign.FeignException;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.StorageClient;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.exception.ChannelApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class PrivateChatAttachmentService {
    private static final String PREFIX = "chat/attachments/v2/";
    /** Meta downloads attachments asynchronously, so its links live longer than the Inbox's (plan D5). */
    static final int META_LINK_TTL_SECONDS = 600;

    private final MessageClient messages;
    private final StorageClient storage;
    private final String token;

    public PrivateChatAttachmentService(MessageClient messages, StorageClient storage,
            @Value("${STORAGE_INTERNAL_TOKEN:}") String token) {
        this.messages = messages;
        this.storage = storage;
        this.token = token;
    }

    public static boolean isPrivate(MessageAttachmentEvent attachment) {
        return attachment != null && isPrivateKey(attachment.getStorageKey());
    }

    private static boolean isPrivateKey(String key) {
        return key != null && key.startsWith(PREFIX);
    }

    public void verify(String tenant, String conversation, String messageId, List<MessageAttachmentEvent> expected) {
        Map<String, Object> response;
        try {
            response = messages.getMessageById(messageId);
        } catch (FeignException ex) {
            throw upstreamFailure("Could not verify stored chat message.", ex);
        } catch (RuntimeException ex) {
            throw new ChannelApiException("Could not verify stored chat message.", 502, null);
        }
        if (tenant == null || tenant.isBlank() || response == null
                || !(response.get("data") instanceof Map<?, ?> row)
                || !messageId.equals(row.get("id")) || !tenant.equals(row.get("tenant_id"))
                || !conversation.equals(row.get("conversation_id")) || !"OUTBOUND".equals(row.get("direction"))
                || !"AGENT".equals(row.get("sender_type")) || !Boolean.FALSE.equals(row.get("is_internal"))
                || !(row.get("attachments") instanceof List<?> stored)
                || stored.size() != expected.size()) {
            throw rejected();
        }
        for (int i = 0; i < expected.size(); i++) {
            var attachment = expected.get(i);
            if (!isPrivate(attachment) || !attachment.getStorageKey().startsWith(PREFIX + tenant + "/")
                    || attachment.getId() == null || attachment.getId().isBlank()
                    || !(stored.get(i) instanceof Map<?, ?> item)
                    || !attachment.getId().equals(item.get("id"))
                    || !attachment.getStorageKey().equals(item.get("storage_key"))
                    || !deliverableMime(item.get("mime_type"))
                    || (attachment.getMimeType() != null && !attachment.getMimeType().equals(item.get("mime_type")))) {
                throw rejected();
            }
        }
    }

    public String sign(String tenant, MessageAttachmentEvent attachment) {
        if (token == null || token.isBlank()) {
            throw new ChannelApiException("Private chat storage token is not configured.", 403, null);
        }
        try {
            var signed = storage.createPrivateChatRead(token, new StorageClient.PrivateChatReadRequest(tenant,
                    attachment.getStorageKey(), attachment.getMimeType(), attachment.getFileName(), null,
                    META_LINK_TTL_SECONDS, false));
            if (signed != null && signed.expiresAt() != null && signed.expiresAt().isAfter(Instant.now())) {
                var uri = URI.create(signed.url());
                if ("https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null) {
                    return signed.url();
                }
            }
        } catch (FeignException ex) {
            throw upstreamFailure("Could not sign private chat attachment.", ex);
        } catch (RuntimeException ex) {
            // Do not expose the Feign request, token, response body, or signed URL.
        }
        throw new ChannelApiException("Could not sign private chat attachment.", 502, null);
    }

    /**
     * message-service already limits uploads to an allowlist. This is a second check that active content
     * (HTML, SVG, XML, script) is never handed to a channel as a link.
     */
    private static boolean deliverableMime(Object value) {
        if (!(value instanceof String mime) || mime.isBlank()) {
            return false;
        }
        String type = mime.toLowerCase(java.util.Locale.ROOT);
        return !(type.contains("html") || type.contains("svg") || type.contains("xml")
                || type.contains("javascript") || type.contains("ecmascript"));
    }

    /** Messenger and Instagram attachment type for a stored MIME type. */
    public static String metaAttachmentType(String mimeType) {
        String type = mimeType == null ? "" : mimeType.toLowerCase(java.util.Locale.ROOT);
        if (type.equals("image/png") || type.equals("image/jpeg") || type.equals("image/gif")
                || type.equals("image/webp")) {
            return "image";
        }
        if (type.startsWith("video/")) {
            return "video";
        }
        if (type.startsWith("audio/")) {
            return "audio";
        }
        return "file";
    }

    public void rememberPrivatePart(String tenant, String conversation, String messageId, String mid) {
        try {
            messages.rememberPrivatePart(messageId, token, Map.of(
                    "tenant_id", tenant, "conversation_id", conversation, "channel_message_id", mid));
        } catch (FeignException ex) {
            throw upstreamFailure("Could not save outbound part reference.", ex);
        } catch (RuntimeException ex) {
            throw new ChannelApiException("Could not save outbound part reference.", 502, null);
        }
    }

    private ChannelApiException upstreamFailure(String message, FeignException ex) {
        int status = ex.status();
        int classification = status >= 400 && status < 500 && status != 408 && status != 429 ? 403 : 502;
        return new ChannelApiException(message, classification, null);
    }

    private ChannelApiException rejected() {
        return new ChannelApiException("Private attachment does not match the stored outbound message.", 403, null);
    }
}
