package iuh.fit.channelservice.listener;

import feign.FeignException;
import iuh.fit.channelservice.client.MessageStatusNotifier;
import iuh.fit.channelservice.util.FailureClassifier;
import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.dto.event.MessageCreatedEvent;
import iuh.fit.channelservice.dto.response.ApiResponse;
import iuh.fit.channelservice.dto.response.ContactChannelResponse;
import iuh.fit.channelservice.dto.response.ConversationDetailResponse;
import iuh.fit.channelservice.config.RabbitMQConfig;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TelegramConversationBinding;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TelegramConversationBindingRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.service.TelegramDeliveryTracker;
import iuh.fit.channelservice.service.TelegramService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
@Slf4j
public class OutboundMessageListener {

    private final ObjectMapper objectMapper;
    private final ConversationClient conversationClient;
    private final ContactClient contactClient;
    private final TenantChannelRepository tenantChannelRepository;
    private final TelegramConversationBindingRepository bindingRepository;
    private final TelegramService telegramService;
    private final TelegramDeliveryTracker deliveryTracker;
    private final MessageStatusNotifier statusNotifier;

    @RabbitListener(queues = RabbitMQConfig.TELEGRAM_OUTBOUND_QUEUE)
    public void onMessage(String payload) {
        MessageCreatedEvent event;
        try {
            event = objectMapper.readValue(payload, MessageCreatedEvent.class);
        } catch (Exception e) {
            log.error("Bỏ qua sự kiện tin nhắn không đọc được: {}", e.getMessage(), e);
            return;
        }
        dispatch(event);
    }

    private void dispatch(MessageCreatedEvent event) {
        if (!"AGENT".equals(event.getSenderType())) {
            return;
        }
        if (Boolean.TRUE.equals(event.getIsInternal())) {
            // Ghi chú nội bộ chỉ dành cho đồng đội, không được gửi cho khách.
            return;
        }
        boolean hasText = event.getContent() != null && !event.getContent().isBlank();
        boolean hasAttachments = event.getAttachmentCount() != null && event.getAttachmentCount() > 0;
        if (!hasText && !hasAttachments) {
            return;
        }

        String messageId = event.getMessageId() != null ? event.getMessageId() : event.getId();
        if (messageId == null || messageId.isBlank()) {
            log.warn("Sự kiện tin nhắn không có messageId nên không chống trùng được, bỏ qua để tránh gửi lặp");
            return;
        }

        Target target = resolveTarget(event);
        if (target == null) {
            return;
        }

        if (!deliveryTracker.claimOutbound(messageId, event.getConversationId())) {
            return;
        }

        DeliveryContext context = new DeliveryContext();
        try {
            deliver(event, messageId, target, hasText, hasAttachments, context);
        } catch (Exception ex) {
            if (FailureClassifier.isPermanentFailure(ex)) {
                log.warn("Không gửi được tin nhắn {} và thử lại cũng vô ích: {}", messageId, ex.getMessage());
                skip(messageId, ex.getMessage());
                return;
            }
            log.error("Gửi tin nhắn {} ra Telegram thất bại (channelId={}, chatId={}): {}",
                    messageId, target.channelId(), context.chatId, ex.getMessage());
            deliveryTracker.markFailed(messageId, target.channel(), context.chatId, ex.getMessage());
            throw ex instanceof RuntimeException runtime ? runtime : new RuntimeException(ex);
        }
    }

    private Target resolveTarget(MessageCreatedEvent event) {
        ConversationDetailResponse conversation = fetchConversation(event.getConversationId());
        if (conversation == null) {
            return null;
        }
        String channelId = conversation.getChannelId();
        if (channelId == null || channelId.isBlank()) {
            log.debug("Conversation {} chưa gắn channelId, bỏ qua gửi ra kênh ngoài", event.getConversationId());
            return null;
        }
        TenantChannel channel = tenantChannelRepository.findById(channelId).orElse(null);
        if (channel != null) {
            return channel.getChannelType() == ChannelType.TELEGRAM
                    ? new Target(conversation, channelId, channel)
                    : null;
        }
        return ChannelType.TELEGRAM.name().equals(conversation.getChannelType())
                ? new Target(conversation, channelId, null)
                : null;
    }

    private void deliver(MessageCreatedEvent event, String messageId, Target target,
            boolean hasText, boolean hasAttachments, DeliveryContext context) {
        ConversationDetailResponse conversation = target.conversation();
        TenantChannel channel = target.channel();
        if (channel == null) {
            log.warn("Không tìm thấy kênh {} của conversation {}", target.channelId(), event.getConversationId());
            skip(messageId, "Không tìm thấy kênh " + target.channelId());
            return;
        }
        if (conversation.getTenantId() != null && !conversation.getTenantId().isBlank()
                && !conversation.getTenantId().equals(channel.getTenantId())) {
            log.error("Bỏ qua gửi tin: conversation {} thuộc tenant {} nhưng kênh {} thuộc tenant {}",
                    event.getConversationId(), conversation.getTenantId(), channel.getId(), channel.getTenantId());
            skip(messageId, "Kênh và conversation khác tenant");
            return;
        }
        if (!channel.isActive()) {
            log.warn("Kênh Telegram {} đang tắt, không gửi tin nhắn của agent", channel.getId());
            skip(messageId, "Kênh đang tạm dừng");
            return;
        }
        if (!hasText) {
            skip(messageId, "Chưa hỗ trợ gửi file đính kèm ra Telegram");
            return;
        }

        String chatId = resolveChatId(messageId, event.getConversationId(), conversation, channel);
        if (chatId == null) {
            return;
        }
        context.chatId = chatId;

        telegramService.sendOutboundText(channel, chatId, event.getContent(),
                deliveryTracker.sentParts(messageId),
                sentParts -> deliveryTracker.markPartSent(messageId, sentParts));
        deliveryTracker.markSent(messageId, channel, chatId);
        statusNotifier.delivered(messageId);
        if (hasAttachments) {
            log.warn("Tin nhắn {} có file đính kèm nhưng mới gửi được phần chữ ra Telegram", messageId);
        }
    }

    private void skip(String messageId, String reason) {
        deliveryTracker.markSkipped(messageId, reason);
        statusNotifier.failed(messageId);
    }

    private String resolveChatId(String messageId, String conversationId,
            ConversationDetailResponse conversation, TenantChannel channel) {
        Optional<TelegramConversationBinding> binding = bindingRepository.findWithChannel(conversationId);
        if (binding.isPresent()) {
            String boundChannelId = binding.get().getChannel().getId();
            if (!channel.getId().equals(boundChannelId)) {
                log.error("Bỏ qua gửi tin {}: binding của conversation {} trỏ sang kênh {} nhưng conversation thuộc kênh {}",
                        messageId, conversationId, boundChannelId, channel.getId());
                skip(messageId, "Binding hội thoại trỏ sang kênh khác");
                return null;
            }
            return binding.get().getChatId();
        }

        List<String> identities = telegramIdentitiesOf(conversation, channel.getTenantId());
        if (identities.isEmpty()) {
            log.warn("Contact {} chưa có định danh Telegram, không gửi được tin", conversation.getContactId());
            skip(messageId, "Contact chưa có định danh Telegram");
            return null;
        }
        if (identities.size() > 1) {
            log.warn("Contact {} có {} định danh Telegram, không xác định được người nhận của conversation {}",
                    conversation.getContactId(), identities.size(), conversationId);
            skip(messageId, "Contact có nhiều định danh Telegram, không xác định được người nhận");
            return null;
        }
        String chatId = identities.get(0);
        bindingRepository.upsert(conversationId, channel.getId(), chatId, chatId);
        return chatId;
    }

    private ConversationDetailResponse fetchConversation(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return null;
        }
        ApiResponse<ConversationDetailResponse> response;
        try {
            response = conversationClient.getConversationById(conversationId);
        } catch (FeignException ex) {
            if (FailureClassifier.isPermanentFailure(ex)) {
                log.warn("Conversation {} không lấy được (HTTP {}), coi như không còn tồn tại",
                        conversationId, ex.status());
                return null;
            }
            throw ex;
        }
        if (response == null || response.getData() == null) {
            log.warn("Không lấy được conversation {}", conversationId);
            return null;
        }
        return response.getData();
    }

    private List<String> telegramIdentitiesOf(ConversationDetailResponse conversation, String tenantId) {
        String contactId = conversation.getContactId();
        if (contactId == null || contactId.isBlank()) {
            return List.of();
        }
        String effectiveTenantId = conversation.getTenantId() != null && !conversation.getTenantId().isBlank()
                ? conversation.getTenantId()
                : tenantId;

        List<ContactChannelResponse> channels = contactClient.getContactChannels(contactId, effectiveTenantId);
        if (channels == null) {
            return List.of();
        }
        return channels.stream()
                .filter(c -> ChannelType.TELEGRAM.name().equals(c.getChannelType()))
                .map(ContactChannelResponse::getExternalUserId)
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .toList();
    }

    private record Target(ConversationDetailResponse conversation, String channelId, TenantChannel channel) {
    }

    private static final class DeliveryContext {
        private String chatId;
    }
}
