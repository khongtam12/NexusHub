package iuh.fit.channelservice.client;

import java.util.Locale;

public enum TelegramUploadMethod {
    ANIMATION("sendAnimation", "animation"),
    PHOTO("sendPhoto", "photo"),
    VIDEO("sendVideo", "video"),
    VOICE("sendVoice", "voice"),
    AUDIO("sendAudio", "audio"),
    DOCUMENT("sendDocument", "document");

    public static final long MAX_PHOTO_BYTES = 10L * 1024 * 1024;

    private final String method;
    private final String field;

    TelegramUploadMethod(String method, String field) {
        this.method = method;
        this.field = field;
    }

    public String method() {
        return method;
    }

    public String field() {
        return field;
    }

    public static TelegramUploadMethod of(String mimeType, long sizeBytes) {
        String normalized = mimeType == null ? "" : mimeType.toLowerCase(Locale.ROOT);
        if (normalized.equals("image/gif")) {
            return ANIMATION;
        }
        if (normalized.startsWith("image/")) {
            return sizeBytes <= MAX_PHOTO_BYTES ? PHOTO : DOCUMENT;
        }
        if (normalized.equals("video/mp4")) {
            return VIDEO;
        }
        if (normalized.equals("audio/ogg")) {
            return VOICE;
        }
        if (normalized.equals("audio/mpeg") || normalized.equals("audio/mp4") || normalized.equals("audio/x-m4a")) {
            return AUDIO;
        }
        return DOCUMENT;
    }
}
