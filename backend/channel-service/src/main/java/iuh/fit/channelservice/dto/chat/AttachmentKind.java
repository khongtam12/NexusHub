package iuh.fit.channelservice.dto.chat;

import java.util.Locale;

public enum AttachmentKind {
    IMAGE,
    STICKER,
    VIDEO,
    AUDIO,
    FILE;

    public String value() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static AttachmentKind fromMimeType(String mimeType) {
        String normalized = mimeType == null ? "" : mimeType.toLowerCase(Locale.ROOT);
        if (normalized.startsWith("image/")) return IMAGE;
        if (normalized.startsWith("video/")) return VIDEO;
        if (normalized.startsWith("audio/")) return AUDIO;
        return FILE;
    }
}
