package iuh.fit.channelservice.service;

import feign.FeignException;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.StorageClient;
import iuh.fit.channelservice.dto.chat.MediaStorageRequest;
import iuh.fit.channelservice.dto.chat.StoredMedia;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.util.ChatUploadPolicy;
import iuh.fit.channelservice.util.WidgetUploadToken;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Files exchanged with Web Widget visitors.
 *
 * <p>Visitors upload through channel-service rather than straight to S3: the widget runs on customer
 * domains, which the bucket's CORS rules do not list. Each upload returns a signed token, and a visitor
 * message may only carry files named by such tokens. Reading goes through short-lived signed links issued
 * after checking that the message belongs to the visitor's own conversation.
 */
@Service
@Slf4j
public class WidgetAttachmentService {

    public static final long MAX_WIDGET_FILE_BYTES = 10L * 1024 * 1024;
    static final int MAX_FILES_PER_MESSAGE = 10;
    static final long UPLOAD_TOKEN_TTL_SECONDS = 30 * 60;
    static final int READ_LINK_TTL_SECONDS = 300;
    private static final String PRIVATE_PREFIX = "chat/attachments/v2/";

    private final ChannelMediaStorage mediaStorage;
    private final StorageClient storageClient;
    private final MessageClient messageClient;
    private final String internalToken;
    private final String uploadSecret;

    public WidgetAttachmentService(ChannelMediaStorage mediaStorage, StorageClient storageClient,
            MessageClient messageClient,
            @Value("${STORAGE_INTERNAL_TOKEN:}") String internalToken,
            @Value("${widget.visitor.token.secret:${WIDGET_VISITOR_TOKEN_SECRET:${FIN_TICKET_INGRESS_SECRET:}}}")
            String uploadSecret) {
        this.mediaStorage = mediaStorage;
        this.storageClient = storageClient;
        this.messageClient = messageClient;
        this.internalToken = internalToken;
        this.uploadSecret = uploadSecret;
    }

    public boolean privateAttachmentsEnabled() {
        return mediaStorage.privateAttachmentsEnabled();
    }

    /** Stores one visitor file and returns the token the visitor sends with its message. */
    public Map<String, Object> upload(TenantChannel channel, String guest, String fileName, String reportedType,
            byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_WIDGET_FILE_BYTES) {
            throw new IllegalArgumentException("Widget file size is outside the allowed range");
        }
        String name = cleanName(fileName);
        String mime = ChatUploadPolicy.resolveMime(name, reportedType);
        if (mime == null) {
            throw new IllegalArgumentException("Unsupported widget file type");
        }
        StoredMedia stored = mediaStorage.storeBytes(bytes, mime, new MediaStorageRequest("widget",
                channel.getTenantId(), channel.getId(), guest, name, mime));
        long expiresAt = Instant.now().getEpochSecond() + UPLOAD_TOKEN_TTL_SECONDS;
        String token = WidgetUploadToken.issue(uploadSecret, new WidgetUploadToken.Claims(channel.getId(), guest,
                stored.storageKey(), stored.fileUrl() == null ? "" : stored.fileUrl(), name, stored.mimeType(),
                stored.size(), expiresAt));
        Map<String, Object> response = new HashMap<>();
        response.put("uploadToken", token);
        response.put("fileName", name);
        response.put("mimeType", stored.mimeType());
        response.put("size", stored.size());
        response.put("expiresAt", expiresAt);
        return response;
    }

    /** Message attachments built only from this visitor's upload tokens. */
    public List<Map<String, Object>> attachmentsFromTokens(TenantChannel channel, String guest, List<String> tokens) {
        if (tokens == null || tokens.isEmpty()) {
            return List.of();
        }
        if (tokens.size() > MAX_FILES_PER_MESSAGE) {
            throw new IllegalArgumentException("Too many widget attachments");
        }
        List<Map<String, Object>> attachments = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String token : tokens) {
            var claims = WidgetUploadToken.verify(uploadSecret, token, channel.getId(), guest);
            if (!seen.add(claims.storageKey())) {
                throw new IllegalArgumentException("Duplicate widget attachment");
            }
            Map<String, Object> attachment = new HashMap<>();
            attachment.put("id", UUID.randomUUID().toString());
            attachment.put("storage_key", claims.storageKey());
            attachment.put("file_url", claims.fileUrl() == null ? "" : claims.fileUrl());
            attachment.put("file_name", claims.fileName());
            attachment.put("mime_type", claims.mimeType());
            attachment.put("file_size_byte", claims.size());
            attachment.put("attachment_kind", kindOf(claims.mimeType()));
            attachments.add(attachment);
        }
        return attachments;
    }

    /**
     * Signed links for the attachments of a message in the visitor's conversation. Internal notes and
     * messages of other conversations are refused; keys always come from the stored message.
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> links(TenantChannel channel, String conversationId, String messageId) {
        Map<String, Object> response = messageClient.getMessageById(messageId);
        Object data = response == null ? null : response.get("data");
        Map<String, Object> message = data instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
        boolean internal = Boolean.TRUE.equals(message.get("is_internal"))
                || "INTERNAL".equals(message.get("direction"));
        if (conversationId == null || !conversationId.equals(message.get("conversation_id"))
                || !channel.getTenantId().equals(message.get("tenant_id")) || internal) {
            throw new IllegalArgumentException("Message does not belong to this widget conversation");
        }
        if (!(message.get("attachments") instanceof List<?> attachments)) {
            return List.of();
        }
        List<Map<String, Object>> links = new ArrayList<>();
        for (int i = 0; i < attachments.size() && links.size() < MAX_FILES_PER_MESSAGE; i++) {
            if (!(attachments.get(i) instanceof Map<?, ?> item)) {
                continue;
            }
            String key = item.get("storage_key") instanceof String value ? value : null;
            Boolean legacy = legacyFlag(channel.getTenantId(), key);
            if (legacy == null) {
                continue;
            }
            var signed = sign(channel.getTenantId(), key, (String) item.get("mime_type"),
                    (String) item.get("file_name"), legacy);
            if (signed == null) {
                continue;
            }
            Map<String, Object> link = new HashMap<>();
            link.put("index", i);
            if (item.get("id") instanceof String id && !id.isBlank()) {
                link.put("id", id);
            }
            link.put("url", signed.url());
            link.put("expiresAt", signed.expiresAt().toString());
            links.add(link);
        }
        return links;
    }

    /**
     * {@code false} for this tenant's v2 key, {@code true} for a legacy key bound to this tenant, and
     * {@code null} for anything else. Pre-v2 agent keys carry no tenant and keep using their stored URL.
     */
    static Boolean legacyFlag(String tenant, String key) {
        if (tenant == null || key == null || key.isBlank() || key.contains("..")) {
            return null;
        }
        String quoted = Pattern.quote(tenant);
        if (key.matches(Pattern.quote(PRIVATE_PREFIX) + quoted + "/[^/]+")) {
            return false;
        }
        if (key.matches("widget/" + quoted + "/[^/]+/[^/]+")
                || key.matches("(facebook|instagram|telegram|zalo_bot)/" + quoted + "/[^/]+/[^/]+/[^/]+")) {
            return true;
        }
        return null;
    }

    private StorageClient.PrivateChatRead sign(String tenant, String key, String mime, String fileName,
            boolean legacy) {
        if (internalToken == null || internalToken.isBlank()) {
            return null;
        }
        try {
            var signed = storageClient.createPrivateChatRead(internalToken, new StorageClient.PrivateChatReadRequest(
                    tenant, key, mime, fileName, null, READ_LINK_TTL_SECONDS, legacy));
            return signed != null && signed.url() != null && signed.url().startsWith("https://")
                    && signed.expiresAt() != null && signed.expiresAt().isAfter(Instant.now()) ? signed : null;
        } catch (FeignException ex) {
            // Never log the key, the URL or the response body.
            log.warn("Could not sign widget attachment status={}", ex.status());
            return null;
        }
    }

    private static String cleanName(String fileName) {
        String name = fileName == null ? "" : fileName.replaceAll("[\\\\/\\r\\n\\x00]", "_").trim();
        if (name.length() > 200) {
            name = name.substring(name.length() - 200);
        }
        return name.isEmpty() ? "file" : name;
    }

    private static String kindOf(String mime) {
        if (mime == null) {
            return "file";
        }
        if (mime.startsWith("image/")) {
            return "image";
        }
        if (mime.startsWith("video/")) {
            return "video";
        }
        return mime.startsWith("audio/") ? "audio" : "file";
    }
}
