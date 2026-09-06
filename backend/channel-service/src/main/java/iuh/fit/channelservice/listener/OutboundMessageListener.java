package iuh.fit.channelservice.listener;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.dto.event.MessageCreatedEvent;
import iuh.fit.channelservice.dto.response.ApiResponse;
import iuh.fit.channelservice.dto.response.ContactChannelResponse;
import iuh.fit.channelservice.dto.response.ConversationDetailResponse;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.service.TelegramService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

/**
 * Nghe sự kiện tin nhắn mới từ message-service và đẩy tin của agent ra kênh
 * ngoài. Đây là chiều ngược lại của webhook: agent trả lời trong Inbox thì khách
 * phải nhận được ngay trên Telegram.
 *
 * Kênh được tra theo {@code channelId} lưu trên conversation, nên tenant có
 * nhiều bot vẫn gửi đúng bot mà khách đang nhắn.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OutboundMessageListener implements MessageListener {

    private final ObjectMapper objectMapper;
    private final ConversationClient conversationClient;
    private final ContactClient contactClient;
    private final TenantChannelRepository tenantChannelRepository;
    private final TelegramService telegramService;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        // Không để lỗi thoát ra ngoài: một tin nhắn hỏng không được làm chết listener
        // của mọi tin nhắn sau đó.
        try {
            MessageCreatedEvent event = objectMapper.readValue(message.getBody(), MessageCreatedEvent.class);
            dispatch(event);
        } catch (Exception e) {
            log.error("Không xử lý được sự kiện tin nhắn để gửi ra kênh ngoài: {}", e.getMessage(), e);
        }
    }

    private void dispatch(MessageCreatedEvent event) {
        if (!"AGENT".equals(event.getSenderType())) {
            return;
        }
        if (Boolean.TRUE.equals(event.getIsInternal())) {
            // Ghi chú nội bộ chỉ dành cho đồng đội, không được gửi cho khách.
            return;
        }
        if (event.getContent() == null || event.getContent().isBlank()) {
            return;
        }

        ConversationDetailResponse conversation = fetchConversation(event.getConversationId());
        if (conversation == null) {
            return;
        }

        String channelId = conversation.getChannelId();
        if (channelId == null || channelId.isBlank()) {
            log.debug("Conversation {} chưa gắn channelId, bỏ qua gửi ra kênh ngoài", event.getConversationId());
            return;
        }

        TenantChannel channel = tenantChannelRepository.findById(channelId).orElse(null);
        if (channel == null) {
            log.warn("Không tìm thấy kênh {} của conversation {}", channelId, event.getConversationId());
            return;
        }
        if (channel.getChannelType() != ChannelType.TELEGRAM) {
            // Web widget tự nhận tin qua realtime; các kênh khác chưa hỗ trợ.
            return;
        }
        if (!channel.isActive()) {
            log.warn("Kênh Telegram {} đang tắt, không gửi tin nhắn của agent", channelId);
            return;
        }

        String chatId = resolveExternalUserId(conversation, channel.getTenantId());
        if (chatId == null) {
            log.warn("Contact {} chưa có định danh Telegram, không gửi được tin", conversation.getContactId());
            return;
        }

        telegramService.sendOutboundText(channel, chatId, event.getContent());
    }

    private ConversationDetailResponse fetchConversation(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return null;
        }
        ApiResponse<ConversationDetailResponse> response = conversationClient.getConversationById(conversationId);
        if (response == null || response.getData() == null) {
            log.warn("Không lấy được conversation {}", conversationId);
            return null;
        }
        return response.getData();
    }

    private String resolveExternalUserId(ConversationDetailResponse conversation, String tenantId) {
        String contactId = conversation.getContactId();
        if (contactId == null || contactId.isBlank()) {
            return null;
        }
        String effectiveTenantId = conversation.getTenantId() != null && !conversation.getTenantId().isBlank()
                ? conversation.getTenantId()
                : tenantId;

        List<ContactChannelResponse> channels = contactClient.getContactChannels(contactId, effectiveTenantId);
        if (channels == null) {
            return null;
        }
        return channels.stream()
                .filter(c -> ChannelType.TELEGRAM.name().equals(c.getChannelType()))
                .map(ContactChannelResponse::getExternalUserId)
                .filter(id -> id != null && !id.isBlank())
                .findFirst()
                .orElse(null);
    }
}
