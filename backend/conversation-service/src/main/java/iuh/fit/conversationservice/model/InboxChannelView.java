package iuh.fit.conversationservice.model;

import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;

import java.util.Arrays;
import java.util.List;

public enum InboxChannelView {
    MESSENGER("messenger", List.of("WEB_WIDGET")),
    EMAIL("email", List.of("EMAIL")),
    SOCIAL("whatsapp", List.of("FB_MESSENGER", "INSTAGRAM", "TELEGRAM", "ZALO_BOT"));

    private final String key;
    private final List<String> channelTypes;

    InboxChannelView(String key, List<String> channelTypes) {
        this.key = key;
        this.channelTypes = channelTypes;
    }

    public String getKey() {
        return key;
    }

    public List<String> getChannelTypes() {
        return channelTypes;
    }

    public static InboxChannelView fromKey(String key) {
        return Arrays.stream(values())
                .filter(view -> view.key.equalsIgnoreCase(key))
                .findFirst()
                .orElseThrow(() -> new AppException(ErrorCode.INBOX_VIEW_INVALID));
    }
}
