package iuh.fit.channelservice.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * Fixed HS256 profile. No algorithm, key lookup or URL is selected by the
 * caller.
 */
public final class WidgetIdentityAssertion {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private WidgetIdentityAssertion() {
    }

    public record Claims(String customerRef, String jti, long exp) {
    }

    public static Claims verify(String token, String key, String tenant, String channel, String guest, long now) {
        if (key == null || key.isBlank() || key.length() < 32 || token == null || token.length() > 4096)
            throw new IllegalArgumentException();
        var p = token.split("\\.", -1);
        if (p.length != 3 || !p[2].matches("[A-Za-z0-9_-]{43}"))
            throw new IllegalArgumentException();
        String signature = FinTicketIngressProof.hmacSha256Base64Url(key, p[0] + "." + p[1]);
        if (!MessageDigest.isEqual(signature.getBytes(StandardCharsets.US_ASCII),
                p[2].getBytes(StandardCharsets.US_ASCII)))
            throw new IllegalArgumentException();
        try {
            JsonNode h = JSON.readTree(Base64.getUrlDecoder().decode(p[0]));
            JsonNode c = JSON.readTree(Base64.getUrlDecoder().decode(p[1]));
            if (h == null || c == null || !"HS256".equals(h.path("alg").textValue()) || h.has("crit")
                    || !tenant.equals(c.path("tenantId").textValue())
                    || !channel.equals(c.path("channelId").textValue())
                    || !guest.equals(c.path("guestId").textValue())
                    || !"widget-order-read".equals(c.path("purpose").textValue())
                    || !c.path("exp").isIntegralNumber() || !c.path("exp").canConvertToLong())
                throw new IllegalArgumentException();
            if (!c.path("iat").isIntegralNumber() || !c.path("iat").canConvertToLong())
                throw new IllegalArgumentException();
            long iat = c.get("iat").longValue(), exp = c.get("exp").longValue();
            String ref = c.path("customerRef").asText(""), jti = c.path("jti").asText("");
            if (iat > now + 5 || iat < now - 120 || exp <= now || exp <= iat || exp > iat + 120 || !c.path("customerRef").isTextual()
                    || !c.path("jti").isTextual()
                    || !ref.matches("[A-Za-z0-9_-]{1,128}") || !jti.matches("[A-Za-z0-9_-]{16,128}"))
                throw new IllegalArgumentException();
            return new Claims(ref, jti, exp);
        } catch (IOException ex) {
            throw new IllegalArgumentException();
        }
    }
}
