package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.KnowledgeClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.config.ChannelMediaRoutes;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.dto.event.MessageCreatedEvent;
import iuh.fit.channelservice.dto.response.WidgetMediaResponse;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.exception.KnowledgeMediaDownloadException;
import feign.FeignException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

@Service
public class ChannelKnowledgeMediaService {
    private final KnowledgeClient knowledgeClient;
    private final MessageClient messageClient;
    private final String publicBaseUrl;
    private final long signedUrlTtlSeconds;
    private final byte[] signingSecret;

    public ChannelKnowledgeMediaService(KnowledgeClient knowledgeClient, MessageClient messageClient,
            @Value("${channel.media.public-base-url}") String publicBaseUrl,
            @Value("${channel.media.url-ttl-seconds:600}") long signedUrlTtlSeconds,
            @Value("${channel.media.signing-secret:}") String signingSecret) {
        if (publicBaseUrl == null || publicBaseUrl.isBlank()) {
            throw new IllegalStateException("CHANNEL_MEDIA_PUBLIC_BASE_URL must be configured");
        }
        if (signedUrlTtlSeconds < 30 || signedUrlTtlSeconds > 3600) {
            throw new IllegalStateException("CHANNEL_MEDIA_URL_TTL_SECONDS must be between 30 and 3600");
        }
        if (signingSecret == null || signingSecret.length() < 32) {
            throw new IllegalStateException("CHANNEL_MEDIA_SIGNING_SECRET must contain at least 32 characters");
        }
        this.knowledgeClient = knowledgeClient;
        this.messageClient = messageClient;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
        this.signedUrlTtlSeconds = signedUrlTtlSeconds;
        this.signingSecret = signingSecret.getBytes(StandardCharsets.UTF_8);
    }

    public List<MessageAttachmentEvent> outboundAttachments(MessageCreatedEvent event) {
        Object raw = event.getPayload() != null ? event.getPayload().get("knowledgeMedia") : null;
        if (!(raw instanceof List<?> items)) return List.of();
        String messageId = event.getMessageId() != null ? event.getMessageId() : event.getId();
        long expires = Instant.now().plusSeconds(signedUrlTtlSeconds).getEpochSecond();
        List<MessageAttachmentEvent> result = new ArrayList<>();
        for (Object item : items) {
            if (!(item instanceof Map<?, ?> media)) continue;
            String assetId = text(media.get("assetId"));
            if (assetId == null || assetId.isBlank()) continue;
            String signature = sign(event.getTenantId(), messageId, assetId, expires);
            String url = publicBaseUrl + ChannelMediaRoutes.PUBLIC_MEDIA_PATH + "/" + messageId + "/" + assetId
                    + "?tenantId=" + event.getTenantId() + "&expires=" + expires + "&signature=" + signature;
            result.add(MessageAttachmentEvent.builder().id(assetId)
                    .knowledgeMediaRef(new MessageAttachmentEvent.KnowledgeMediaRef(messageId, assetId))
                    .fileName(orElse(media.get("label"), "knowledge-media"))
                    .mimeType(orElse(media.get("contentType"), MediaType.APPLICATION_OCTET_STREAM_VALUE))
                    .fileUrl(url).disposition("attachment").inline(false).build());
        }
        return result;
    }

    public WidgetMediaResponse downloadSigned(String tenantId, String messageId, String assetId, long expires, String signature) {
        if (expires < Instant.now().getEpochSecond()
                || !MessageDigest.isEqual(sign(tenantId, messageId, assetId, expires).getBytes(StandardCharsets.US_ASCII),
                        Optional.ofNullable(signature).orElse("").getBytes(StandardCharsets.US_ASCII))) {
            throw new IllegalArgumentException("Media link is invalid or expired");
        }
        return readMessageAsset(tenantId, messageId, assetId);
    }

    public MediaContent downloadForOutbound(String tenantId, MessageAttachmentEvent.KnowledgeMediaRef ref, long maxBytes) {
        try {
            WidgetMediaResponse media = readMessageAsset(tenantId, ref.messageId(), ref.assetId());
            if (media.bytes().length > maxBytes) {
                throw new KnowledgeMediaDownloadException("Knowledge attachment exceeds outbound size limit", 400);
            }
            return new MediaContent(media.bytes(), media.contentType());
        } catch (IllegalArgumentException ex) {
            throw new KnowledgeMediaDownloadException("Knowledge attachment does not belong to the message or is unavailable", 404);
        } catch (FeignException ex) {
            int status = ex.status();
            int deliveryCode = status == 400 || status == 401 || status == 403 || status == 404 ? status : 503;
            throw new KnowledgeMediaDownloadException("Could not read Knowledge attachment (HTTP " + status + ")", deliveryCode);
        }
    }

    private WidgetMediaResponse readMessageAsset(String tenantId, String messageId, String assetId) {
        if (tenantId == null || tenantId.isBlank() || messageId == null || messageId.isBlank()
                || assetId == null || assetId.isBlank()) {
            throw new IllegalArgumentException("Incomplete media scope");
        }
        Map<String, Object> message = unwrap(messageClient.getMessageById(messageId));
        if (!tenantId.equals(first(message, "tenant_id", "tenantId")) || !containsAsset(message.get("payload"), assetId)) {
            throw new IllegalArgumentException("Media does not belong to this message");
        }
        ResponseEntity<byte[]> response = knowledgeClient.downloadMedia(tenantId, assetId);
        if (response == null || response.getBody() == null || response.getBody().length == 0) {
            throw new IllegalArgumentException("Media is no longer available");
        }
        MediaType type = response.getHeaders().getContentType();
        return new WidgetMediaResponse(response.getBody(), type != null ? type.toString() : MediaType.APPLICATION_OCTET_STREAM_VALUE);
    }

    private String sign(String tenantId, String messageId, String assetId, long expires) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingSecret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((tenantId + ":" + messageId + ":" + assetId + ":" + expires).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) { throw new IllegalStateException("Could not sign media URL", ex); }
    }
    @SuppressWarnings("unchecked") private static Map<String, Object> unwrap(Map<String, Object> response) {
        Object data = response != null ? response.get("data") : null;
        return data instanceof Map<?, ?> map ? (Map<String, Object>) map : response == null ? Map.of() : response;
    }
    private static boolean containsAsset(Object rawPayload, String assetId) {
        if (!(rawPayload instanceof Map<?, ?> payload) || !(payload.get("knowledgeMedia") instanceof List<?> media)) return false;
        return media.stream().anyMatch(item -> item instanceof Map<?, ?> map && assetId.equals(text(map.get("assetId"))));
    }
    private static String first(Map<String, Object> map, String a, String b) { return text(map.containsKey(a) ? map.get(a) : map.get(b)); }
    private static String text(Object value) { return value == null ? null : String.valueOf(value); }
    private static String orElse(Object value, String fallback) { String text = text(value); return text == null || text.isBlank() ? fallback : text; }
}
