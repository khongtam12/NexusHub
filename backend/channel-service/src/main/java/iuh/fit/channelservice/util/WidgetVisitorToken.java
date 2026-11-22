package iuh.fit.channelservice.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.UUID;

/**
 * Server-minted HMAC-SHA256 visitor session token for Web Widget.
 * Binds a random guestId to a specific widget channelId and expiration timestamp so clients
 * cannot forge another visitor's guestId to trigger Fin Ticket READ/WRITE tools.
 */
public final class WidgetVisitorToken {

    private static final String VERSION = "v1";
    private static final long DEFAULT_TTL_SECONDS = 30L * 24 * 60 * 60; // 30 days

    private WidgetVisitorToken() {
    }

    public record IssuedSession(String guestId, String visitorToken, long expiresAt) {
    }

    public static IssuedSession issue(String secret, String channelId) {
        return issue(secret, channelId, Instant.now().getEpochSecond() + DEFAULT_TTL_SECONDS);
    }

    public static IssuedSession issue(String secret, String channelId, long expiresAtEpochSec) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("Widget visitor token secret is not configured");
        }
        if (channelId == null || channelId.isBlank()) {
            throw new IllegalArgumentException("channelId is required");
        }
        String guestId = "guest_" + UUID.randomUUID().toString().replace("-", "");
        String sig = sign(secret, channelId, guestId, expiresAtEpochSec);
        String token = VERSION + "." + guestId + "." + expiresAtEpochSec + "." + sig;
        return new IssuedSession(guestId, token, expiresAtEpochSec);
    }

    public static boolean verify(String secret, String channelId, String guestId, String token) {
        return verify(secret, channelId, guestId, token, Instant.now().getEpochSecond());
    }

    public static boolean verify(String secret, String channelId, String guestId, String token, long nowEpochSec) {
        if (secret == null || secret.isBlank()
                || channelId == null || channelId.isBlank()
                || guestId == null || guestId.isBlank()
                || token == null || token.isBlank()) {
            return false;
        }
        String[] parts = token.split("\\.");
        if (parts.length != 4 || !VERSION.equals(parts[0])) {
            return false;
        }
        String tokenGuestId = parts[1];
        if (!guestId.equals(tokenGuestId)) {
            return false;
        }
        long expiresAt;
        try {
            expiresAt = Long.parseLong(parts[2]);
        } catch (NumberFormatException ex) {
            return false;
        }
        if (expiresAt < nowEpochSec) {
            return false;
        }
        String expected = sign(secret, channelId, tokenGuestId, expiresAt);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                parts[3].getBytes(StandardCharsets.UTF_8));
    }

    private static String sign(String secret, String channelId, String guestId, long expiresAt) {
        String claim = String.join("\n", "widget-visitor-v1", channelId, guestId, Long.toString(expiresAt));
        return FinTicketIngressProof.hmacSha256Base64Url(secret, claim);
    }
}

