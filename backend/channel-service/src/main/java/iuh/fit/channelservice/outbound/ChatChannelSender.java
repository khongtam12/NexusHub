package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;

import java.util.function.IntConsumer;

/**
 * Gửi tin trả lời của agent ra một loại kênh chat. Kênh nào có bean này thì
 * {@link iuh.fit.channelservice.listener.OutboundMessageListener} mới gửi tin ra kênh đó.
 */
public interface ChatChannelSender {

    ChannelType type();

    /** Tên hiển thị trong log và lý do bỏ qua, ví dụ "Telegram". */
    String displayName();

    /**
     * Gửi phần chữ. Kênh tự chia tin dài theo giới hạn riêng; phải bỏ qua
     * {@code alreadySentParts} phần đầu (đã gửi ở lần giao trước) và báo tiến độ qua
     * {@code onPartSent} để lần giao lại không gửi trùng.
     */
    void sendText(TenantChannel channel, String recipientExternalId, String text,
            int alreadySentParts, IntConsumer onPartSent);
}
