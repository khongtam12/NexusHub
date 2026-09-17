package iuh.fit.channelservice.listener;

import feign.FeignException;
import iuh.fit.channelservice.client.MessageStatusNotifier;
import iuh.fit.channelservice.outbound.ChatChannelSender;
import iuh.fit.channelservice.outbound.ChatChannelSenders;
import iuh.fit.channelservice.util.FailureClassifier;
import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.dto.event.MessageCreatedEvent;
import iuh.fit.channelservice.dto.response.ApiResponse;
import iuh.fit.channelservice.dto.response.ContactChannelResponse;
import iuh.fit.channelservice.dto.response.ConversationDetailResponse;
import iuh.fit.channelservice.config.RabbitMQConfig;
import iuh.fit.channelservice.model.ChannelConversationBinding;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelConversationBindingRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.service.ChannelDeliveryTracker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;

/**
 * Gửi tin trả lời của agent ra các kênh chat ngoài. Kênh nào có {@link ChatChannelSender}
 * thì được gửi; các kênh khác (widget, email) bị bỏ qua trước khi ghi bất kỳ bản ghi gửi nào.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OutboundMessageListener {

    private final ObjectMapper objectMapper;
    private final ConversationClient conversationClient;
    private final ContactClient contactClient;
    private final TenantChannelRepository tenantChannelRepository;
    private final ChannelConversationBindingRepository bindingRepository;
    private final ChatChannelSenders senders;
    private final ChannelDeliveryTracker deliveryTracker;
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
            log.error("Gửi tin nhắn {} ra {} thất bại (channelId={}, recipient={}): {}",
                    messageId, target.sender().displayName(), target.channelId(), context.recipientId, ex.getMessage());
            deliveryTracker.markFailed(messageId, target.channel(), context.recipientId, ex.getMessage());
            throw ex instanceof RuntimeException runtime ? runtime : new RuntimeException(ex);
        }
    }

    /**
     * Chỉ trả về đích khi kênh có sender. Kênh đã bị xoá cứng thì không còn dòng
     * tenant_channels, nên dựa vào loại kênh conversation còn ghi lại để quyết định có
     * cần báo cho agent là tin không tới hay không.
     */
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
        Optional<ChatChannelSender> sender = channel != null
                ? senders.find(channel.getChannelType())
                : senders.find(conversation.getChannelType());
        return sender.map(found -> new Target(conversation, channelId, channel, found)).orElse(null);
    }

    private void deliver(MessageCreatedEvent event, String messageId, Target target,
            boolean hasText, boolean hasAttachments, DeliveryContext context) {
        ConversationDetailResponse conversation = target.conversation();
        TenantChannel channel = target.channel();
        ChatChannelSender sender = target.sender();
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
            log.warn("Kênh {} {} đang tắt, không gửi tin nhắn của agent", sender.displayName(), channel.getId());
            skip(messageId, "Kênh đang tạm dừng");
            return;
        }
        if (!hasText) {
            skip(messageId, "Chưa hỗ trợ gửi file đính kèm ra " + sender.displayName());
            return;
        }

        String recipientId = resolveRecipient(messageId, event.getConversationId(), conversation, channel, sender);
        if (recipientId == null) {
            return;
        }
        context.recipientId = recipientId;

        sender.sendText(channel, recipientId, event.getContent(),
                deliveryTracker.sentParts(messageId),
                sentParts -> deliveryTracker.markPartSent(messageId, sentParts));
        deliveryTracker.markSent(messageId, channel, recipientId);
        statusNotifier.delivered(messageId);
        if (hasAttachments) {
            log.warn("Tin nhắn {} có file đính kèm nhưng mới gửi được phần chữ ra {}", messageId, sender.displayName());
        }
    }

    private void skip(String messageId, String reason) {
        deliveryTracker.markSkipped(messageId, reason);
        statusNotifier.failed(messageId);
    }

    private String resolveRecipient(String messageId, String conversationId,
            ConversationDetailResponse conversation, TenantChannel channel, ChatChannelSender sender) {
        Optional<ChannelConversationBinding> binding = bindingRepository.findWithChannel(conversationId);
        if (binding.isPresent()) {
            String boundChannelId = binding.get().getChannel().getId();
            if (!channel.getId().equals(boundChannelId)) {
                log.error("Bỏ qua gửi tin {}: binding của conversation {} trỏ sang kênh {} nhưng conversation thuộc kênh {}",
                        messageId, conversationId, boundChannelId, channel.getId());
                skip(messageId, "Binding hội thoại trỏ sang kênh khác");
                return null;
            }
            return binding.get().getExternalChatId();
        }

        String channelName = sender.displayName();
        List<String> identities = identitiesOf(conversation, channel);
        if (identities.isEmpty()) {
            log.warn("Contact {} chưa có định danh {}, không gửi được tin", conversation.getContactId(), channelName);
            skip(messageId, "Contact chưa có định danh " + channelName);
            return null;
        }
        if (identities.size() > 1) {
            log.warn("Contact {} có {} định danh {}, không xác định được người nhận của conversation {}",
                    conversation.getContactId(), identities.size(), channelName, conversationId);
            skip(messageId, "Contact có nhiều định danh " + channelName + ", không xác định được người nhận");
            return null;
        }
        String recipientId = identities.get(0);
        bindingRepository.upsert(conversationId, channel.getId(), recipientId, recipientId);
        return recipientId;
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

    /** Định danh của contact trên đúng loại kênh đang gửi, không lẫn định danh kênh khác. */
    private List<String> identitiesOf(ConversationDetailResponse conversation, TenantChannel channel) {
        String contactId = conversation.getContactId();
        if (contactId == null || contactId.isBlank()) {
            return List.of();
        }
        String effectiveTenantId = conversation.getTenantId() != null && !conversation.getTenantId().isBlank()
                ? conversation.getTenantId()
                : channel.getTenantId();

        List<ContactChannelResponse> channels = contactClient.getContactChannels(contactId, effectiveTenantId);
        if (channels == null) {
            return List.of();
        }
        String channelType = channel.getChannelType().name();
        return channels.stream()
                .filter(c -> channelType.equals(c.getChannelType()))
                .map(ContactChannelResponse::getExternalUserId)
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .toList();
    }

    private record Target(ConversationDetailResponse conversation, String channelId, TenantChannel channel,
            ChatChannelSender sender) {
    }

    private static final class DeliveryContext {
        private String recipientId;
    }
}
