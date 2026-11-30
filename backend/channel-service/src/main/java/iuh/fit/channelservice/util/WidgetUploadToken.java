package iuh.fit.channelservice.util;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

/**
 * Proof that channel-service stored a file for one widget visitor. The visitor sends this token with the
 * message instead of naming a storage key or URL, so a message can only carry files the server stored for
 * that same channel and visitor.
 */
public final class WidgetUploadToken {

    private static final String DOMAIN = "widget-upload-v1";
    private static final ObjectMapper JSON = new ObjectMapper();

    private WidgetUploadToken() {
    }

    /** {@code fileUrl} is empty for private uploads; it is set only by the legacy public-URL flow. */
    public record Claims(String channelId, String guest, String storageKey, String fileUrl, String fileName,
            String mimeType, long size, long expiresAt) {
    }

    public static String issue(String secret, Claims claims) {
        requireSecret(secret);
        try {
            String payload = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(JSON.writeValueAsBytes(claims));
            return payload + "." + FinTicketIngressProof.hmacSha256Base64Url(secret, DOMAIN + "\n" + payload);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Could not encode widget upload token", e);
        }
    }

    /** Returns the claims when the token is authentic, unexpired and bound to this channel and visitor. */
    public static Claims verify(String secret, String token, String channelId, String guest, long nowEpochSec) {
        requireSecret(secret);
        if (token == null || token.length() > 4096 || channelId == null || guest == null) {
            throw new IllegalArgumentException("Invalid widget upload token");
        }
        int dot = token.indexOf('.');
        if (dot <= 0 || dot != token.lastIndexOf('.')) {
            throw new IllegalArgumentException("Invalid widget upload token");
        }
        String payload = token.substring(0, dot);
        String expected = FinTicketIngressProof.hmacSha256Base64Url(secret, DOMAIN + "\n" + payload);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                token.substring(dot + 1).getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Invalid widget upload token");
        }
        Claims claims;
        try {
            claims = JSON.readValue(Base64.getUrlDecoder().decode(payload), Claims.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid widget upload token");
        }
        if (!channelId.equals(claims.channelId()) || !guest.equals(claims.guest())
                || claims.expiresAt() < nowEpochSec || claims.storageKey() == null || claims.storageKey().isBlank()) {
            throw new IllegalArgumentException("Invalid widget upload token");
        }
        return claims;
    }

    public static Claims verify(String secret, String token, String channelId, String guest) {
        return verify(secret, token, channelId, guest, Instant.now().getEpochSecond());
    }

    private static void requireSecret(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("Widget upload token secret is not configured");
        }
    }
}
