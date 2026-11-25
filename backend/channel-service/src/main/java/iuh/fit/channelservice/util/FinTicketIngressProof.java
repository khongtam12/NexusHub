package iuh.fit.channelservice.util;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;

/**
 * Signs verified inbound customer messages with an HMAC-SHA256 proof consumed by ai-service
 * before enabling Fin Ticket READ/WRITE tools.
 */
public final class FinTicketIngressProof {

    private FinTicketIngressProof() {
    }

    public static String sign(
            String secret,
            String tenantId,
            String channelId,
            String conversationId,
            String contactId,
            String channelMessageId,
            String content) {
        if (secret == null || secret.isBlank()
                || tenantId == null || tenantId.isBlank()
                || channelId == null || channelId.isBlank()
                || conversationId == null || conversationId.isBlank()
                || contactId == null || contactId.isBlank()
                || channelMessageId == null || channelMessageId.isBlank()
                || content == null) {
            return null;
        }
        String claim = String.join("\n", "fin-ticket-v1", tenantId, channelId,
                conversationId, contactId, channelMessageId, content);
        return hmacSha256Base64Url(secret, claim);
    }

    public static String hmacSha256Base64Url(String secret, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Unable to compute HMAC-SHA256", e);
        }
    }
}

