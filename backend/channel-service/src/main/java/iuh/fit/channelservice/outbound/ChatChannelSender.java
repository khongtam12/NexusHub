package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

/**
 * Gửi tin trả lời của agent ra một loại kênh chat. Kênh nào có bean này thì
 * {@link iuh.fit.channelservice.listener.OutboundMessageListener} mới gửi tin ra kênh đó.
 */
public interface ChatChannelSender {

    ChannelType type();

    /** Tên hiển thị trong log và lý do bỏ qua, ví dụ "Telegram". */
    String displayName();

    default String platformKey() {
        return null;
    }

    /**
     * Gửi phần chữ. Kênh tự chia tin dài theo giới hạn riêng; phải bỏ qua
     * {@code alreadySentParts} phần đầu (đã gửi ở lần giao trước) và báo tiến độ qua
     * {@code onPartSent} để lần giao lại không gửi trùng.
     */
    String sendText(TenantChannel channel, String recipientExternalId, String text,
            int alreadySentParts, IntConsumer onPartSent);

    default String sendText(TenantChannel channel, String recipientExternalId, String text,
            int alreadySentParts, IntConsumer onPartSent, String replyToPlatformMessageId) {
        return sendText(channel, recipientExternalId, text, alreadySentParts, onPartSent);
    }

    default boolean supportsReactionSync() {
        return false;
    }

    default String normalizeReaction(String emoji) {
        return emoji;
    }

    default void setReaction(TenantChannel channel, String recipientExternalId, String targetPlatformRef,
            String emojiOrNull) {
        throw new UnsupportedOperationException("Kênh " + displayName() + " chưa hỗ trợ đồng bộ cảm xúc.");
    }

    default boolean supportsAttachments() {
        return false;
    }

    default boolean supportsPrivateImages() {
        return false;
    }

    /**
     * True when the sender uploads attachment bytes itself and reads private v2 files by key through
     * storage-service, so private attachments can go through {@link #sendAttachments}.
     */
    default boolean supportsPrivateAttachmentBytes() {
        return false;
    }

    default void sendPrivateImages(TenantChannel channel, String recipient, String text, String replyTo,
            List<MessageAttachmentEvent> attachments, int alreadySent, Function<MessageAttachmentEvent, String> sign,
            BiConsumer<Integer, String> onPartSent) {
        throw new UnsupportedOperationException("Private image delivery is not enabled for this sender.");
    }

    default String sendAttachments(TenantChannel channel, String recipientExternalId,
            List<MessageAttachmentEvent> attachments, int alreadySentAttachments, IntConsumer onAttachmentSent) {
        throw new UnsupportedOperationException("Kênh " + displayName() + " chưa hỗ trợ gửi file đính kèm.");
    }

    default boolean supportsCaption(String text, List<MessageAttachmentEvent> attachments) {
        return false;
    }

    default String sendAttachmentsWithCaption(TenantChannel channel, String recipientExternalId,
            List<MessageAttachmentEvent> attachments, String caption, int alreadySentAttachments,
            IntConsumer onAttachmentSent) {
        throw new UnsupportedOperationException("Kênh " + displayName() + " chưa hỗ trợ gửi chú thích kèm tệp.");
    }
}
