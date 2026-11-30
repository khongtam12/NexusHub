package iuh.fit.channelservice.util;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Pattern;

public final class InstagramMessageIds {
    private static final Pattern PAYLOAD = Pattern.compile(
            "^(new_ig_dm_item|ig_dm_item):([0-9]+:[A-Za-z0-9_-]+:[0-9]+:[0-9]+:[0-9]+)$");

    private InstagramMessageIds() {}

    public static Optional<String> alternative(String mid) {
        if (mid == null || mid.isBlank() || mid.length() > 1024) {
            return Optional.empty();
        }
        try {
            String unescaped = mid.replace("ZD", "=").replace("ZC", "/").replace("ZB", "+").replace("ZA", "Z");
            String decoded = new String(Base64.getDecoder().decode(unescaped), StandardCharsets.US_ASCII);
            var payload = PAYLOAD.matcher(decoded);
            if (!payload.matches() || !encode(decoded).equals(mid)) {
                return Optional.empty();
            }
            String type = "new_ig_dm_item".equals(payload.group(1)) ? "ig_dm_item" : "new_ig_dm_item";
            return Optional.of(encode(type + ":" + payload.group(2)));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private static String encode(String payload) {
        return Base64.getEncoder().encodeToString(payload.getBytes(StandardCharsets.US_ASCII))
                .replace("Z", "ZA").replace("+", "ZB").replace("/", "ZC").replace("=", "ZD");
    }
}
