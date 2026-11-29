package iuh.fit.channelservice.util;

import iuh.fit.channelservice.model.ChannelType;

import java.util.Optional;

public final class ChannelMessageIds {

    public static final String FACEBOOK = "facebook";
    public static final String INSTAGRAM = "instagram";
    public static final String TELEGRAM = "telegram";
    public static final String ZALO_BOT = "zalo_bot";

    private static final String SEPARATOR = ":";

    private ChannelMessageIds() {
    }

    public static String platformKeyOf(ChannelType channelType) {
        if (channelType == null) {
            return null;
        }
        return switch (channelType) {
            case FB_MESSENGER -> FACEBOOK;
            case INSTAGRAM -> INSTAGRAM;
            case TELEGRAM -> TELEGRAM;
            case ZALO_BOT -> ZALO_BOT;
            default -> null;
        };
    }

    public static String build(String platformKey, String channelId, String platformRef) {
        requireText(platformKey, "platformKey");
        requireText(channelId, "channelId");
        requireText(platformRef, "platformRef");
        return prefix(platformKey, channelId) + platformRef;
    }

    public static Optional<String> parse(String platformKey, String channelId, String channelMessageId) {
        if (isBlank(platformKey) || isBlank(channelId) || isBlank(channelMessageId)) {
            return Optional.empty();
        }
        String prefix = prefix(platformKey, channelId);
        if (!channelMessageId.startsWith(prefix) || channelMessageId.length() == prefix.length()) {
            return Optional.empty();
        }
        return Optional.of(channelMessageId.substring(prefix.length()));
    }

    private static String prefix(String platformKey, String channelId) {
        return platformKey + SEPARATOR + channelId + SEPARATOR;
    }

    private static void requireText(String value, String name) {
        if (isBlank(value)) {
            throw new IllegalArgumentException("Missing " + name + " for channel message id.");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
