package iuh.fit.channelservice.listener;

import feign.FeignException;
import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.MessageStatusNotifier;
import iuh.fit.channelservice.config.RabbitMQConfig;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.service.ZaloBotService;
import iuh.fit.channelservice.util.ChatUploadPolicy;
import iuh.fit.channelservice.dto.event.MessageCreatedEvent;
import iuh.fit.channelservice.dto.event.MessageReactionChangedEvent;
import iuh.fit.channelservice.dto.response.ApiResponse;
import iuh.fit.channelservice.dto.response.ContactChannelResponse;
import iuh.fit.channelservice.dto.response.ConversationDetailResponse;
import iuh.fit.channelservice.model.ChannelConversationBinding;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.exception.ChannelApiException;
import iuh.fit.channelservice.exception.MediaTransferException;
import iuh.fit.channelservice.exception.ZaloBotApiException;
import iuh.fit.channelservice.outbound.CampaignDeliveryReporter;
import iuh.fit.channelservice.outbound.CampaignFailureCode;
import iuh.fit.channelservice.outbound.ChatChannelSender;
import iuh.fit.channelservice.outbound.ChatChannelSenders;
import iuh.fit.channelservice.outbound.ReactionSyncService;
import iuh.fit.channelservice.repository.ChannelConversationBindingRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.service.ChannelDeliveryTracker;
import iuh.fit.channelservice.service.ChannelKnowledgeMediaService;
import iuh.fit.channelservice.service.FacebookService;
import iuh.fit.channelservice.service.PrivateChatAttachmentService;
import iuh.fit.channelservice.util.ChannelMessageIds;
import iuh.fit.channelservice.util.FailureClassifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Gửi tin trả lời của agent ra các kênh chat ngoài. Kênh nào có
 * {@link ChatChannelSender}
 * thì được gửi; các kênh khác như widget/email sẽ bị bỏ qua trước khi ghi trạng
 * thái gửi.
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
    private final MessageClient messageClient;
    private final FacebookService facebookService;
    private final ReactionSyncService reactionSyncService;
    private final ChannelKnowledgeMediaService knowledgeMediaService;
    private final CampaignDeliveryReporter campaignDeliveryReporter;
    private final PrivateChatAttachmentService privateChatAttachments;

    @RabbitListener(queues = RabbitMQConfig.TELEGRAM_OUTBOUND_QUEUE)
    public void onMessage(String payload) {
        Map<String, Object> raw;
        try {
            raw = objectMapper.readValue(payload, Map.class);
        } catch (Exception e) {
            log.error("Bỏ qua sự kiện outbound không đọc được: {}", e.getMessage(), e);
            return;
        }
        if ("message.reaction_changed".equals(stringValue(raw.get("type")))) {
            try {
                dispatchReaction(objectMapper.readValue(payload, MessageReactionChangedEvent.class));
            } catch (Exception ex) {
                // Let the listener container retry and dead-letter this outbound command.
                throw ex instanceof RuntimeException runtime ? runtime
                        : new IllegalStateException("Could not dispatch outbound reaction", ex);
            }
            return;
        }

        MessageCreatedEvent event;
        try {
            event = objectMapper.readValue(payload, MessageCreatedEvent.class);
        } catch (Exception e) {
            log.error("Bỏ qua sự kiện tin nhắn không đọc được: {}", e.getMessage(), e);
            return;
        }
        dispatch(event);
    }

    private void dispatchReaction(MessageReactionChangedEvent event) {
        if (event == null || !"AGENT".equals(event.getSenderType())) {
            return;
        }
        if (event.getMessageId() == null || event.getMessageId().isBlank()
                || event.getConversationId() == null || event.getConversationId().isBlank()) {
            log.warn("Bỏ qua reaction outbound do thiếu messageId/conversationId");
            return;
        }

        Target target = resolveTarget(event.getConversationId());
        if (target == null || target.channel() == null) {
            return;
        }
        if (target.sender().supportsReactionSync()) {
            syncReaction(event, target);
            return;
        }
        if (target.channel().getChannelType() == null
                || !"FB_MESSENGER".equals(target.channel().getChannelType().name())) {
            return;
        }
        if (!target.channel().isActive()) {
            log.warn("Kênh Facebook {} đang tắt, không gửi reaction {}", target.channel().getId(),
                    event.getMessageId());
            return;
        }

        String recipientId = resolveRecipient(event.getMessageId(), event.getConversationId(),
                target.conversation(), target.channel(), target.sender());
        if (recipientId == null) {
            return;
        }

        try {
            facebookService.sendOutboundReaction(target.channel(), recipientId, event.getMessageId(),
                    event.getEmoji(), event.getAction());
        } catch (RuntimeException ex) {
            log.warn("Facebook reaction delivery failed and will be retried messageId={} action={} emoji={}: {}",
                    event.getMessageId(), event.getAction(), event.getEmoji(), ex.getMessage());
            throw ex;
        }
    }

    private void syncReaction(MessageReactionChangedEvent event, Target target) {
        TenantChannel channel = target.channel();
        if (!channel.isActive()) {
            log.warn("Kênh {} {} đang tắt, không đồng bộ cảm xúc của tin {}", target.sender().displayName(),
                    channel.getId(), event.getMessageId());
            return;
        }
        Optional<String> recipientId = findRecipient(event.getConversationId(), target.conversation(), channel);
        if (recipientId.isEmpty()) {
            log.warn("Không xác định được người nhận để đồng bộ cảm xúc conversation={} channelId={}",
                    event.getConversationId(), channel.getId());
            return;
        }
        reactionSyncService.sync(channel, target.sender(), recipientId.get(), event.getMessageId(),
                target.conversation().getContactId());
    }

    private Optional<String> findRecipient(String conversationId, ConversationDetailResponse conversation,
            TenantChannel channel) {
        Optional<ChannelConversationBinding> binding = bindingRepository.findWithChannel(conversationId);
        if (binding.isPresent()) {
            return channel.getId().equals(binding.get().getChannel().getId())
                    ? Optional.ofNullable(binding.get().getExternalChatId())
                    : Optional.empty();
        }
        List<String> identities = identitiesOf(conversation, channel);
        return identities.size() == 1 ? Optional.of(identities.get(0)) : Optional.empty();
    }

    private void dispatch(MessageCreatedEvent event) {
        if (!"AGENT".equals(event.getSenderType()) && !"BOT".equals(event.getSenderType())) {
            return;
        }
        if (Boolean.TRUE.equals(event.getIsInternal())) {
            return;
        }
        if (event.getSenderId() != null && event.getSenderId().startsWith("ig-app:")) {
            return;
        }

        List<MessageAttachmentEvent> attachments = new java.util.ArrayList<>();
        if (event.getAttachments() != null)
            attachments.addAll(event.getAttachments());
        attachments.addAll(knowledgeMediaService.outboundAttachments(event));
        event.setAttachments(attachments);
        int declaredAttachmentCount = event.getAttachmentCount() != null ? event.getAttachmentCount() : 0;
        event.setAttachmentCount(Math.max(declaredAttachmentCount, attachments.size()));

        boolean hasText = event.getContent() != null && !event.getContent().isBlank();
        boolean hasAttachments = event.getAttachmentCount() > 0;
        if (!hasText && !hasAttachments) {
            return;
        }

        String messageId = event.getMessageId() != null ? event.getMessageId() : event.getId();
        if (messageId == null || messageId.isBlank()) {
            log.warn("Sự kiện tin nhắn không có messageId nên không chống trùng được, bỏ qua để tránh gửi lặp");
            return;
        }

        Target target = resolveTarget(event.getConversationId());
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
                skip(event, messageId, CampaignFailureCode.of(ex), ex.getMessage());
                return;
            }
            log.error("Gửi tin nhắn {} ra {} thất bại (channelId={}, recipient={}): {}",
                    messageId, target.sender().displayName(), target.channelId(), context.recipientId, ex.getMessage());
            deliveryTracker.markFailed(messageId, target.channel(), context.recipientId, ex.getMessage());
            throw ex instanceof RuntimeException runtime ? runtime : new RuntimeException(ex);
        }
    }

    private Target resolveTarget(String conversationId) {
        ConversationDetailResponse conversation = fetchConversation(conversationId);
        if (conversation == null) {
            return null;
        }

        String channelId = conversation.getChannelId();
        if (channelId == null || channelId.isBlank()) {
            log.debug("Conversation {} chưa gắn channelId, bỏ qua gửi ra kênh ngoài", conversationId);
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
            skip(event, messageId, CampaignFailureCode.CHANNEL_UNAVAILABLE, "Không tìm thấy kênh " + target.channelId());
            return;
        }
        if (conversation.getTenantId() != null && !conversation.getTenantId().isBlank()
                && !conversation.getTenantId().equals(channel.getTenantId())) {
            log.error("Bỏ qua gửi tin: conversation {} thuộc tenant {} nhưng kênh {} thuộc tenant {}",
                    event.getConversationId(), conversation.getTenantId(), channel.getId(), channel.getTenantId());
            skip(event, messageId, CampaignFailureCode.CHANNEL_UNAVAILABLE, "Kênh và conversation khác tenant");
            return;
        }
        if (!channel.isActive()) {
            log.warn("Kênh {} {} đang tắt, không gửi tin nhắn của agent", sender.displayName(), channel.getId());
            skip(event, messageId, CampaignFailureCode.CHANNEL_UNAVAILABLE, "Kênh đang tạm dừng");
            return;
        }
        String recipientId = resolveRecipient(event, messageId, event.getConversationId(), conversation, channel,
                sender);
        if (recipientId == null) {
            return;
        }
        context.recipientId = recipientId;

        boolean shouldSendText = hasText && !isAttachmentOnlyPlaceholder(event.getContent(), hasAttachments);
        // Reject known incompatibilities before sending text or any part of the attachment batch.
        if (hasAttachments && "AGENT".equals(event.getSenderType())) {
            String unsupported = unsupportedAgentAttachments(platformKeyOf(channel, sender), event.getAttachments());
            if (unsupported != null) throw new ChannelApiException(unsupported, 400, null);
        }
        if (event.getAttachments().stream().anyMatch(PrivateChatAttachmentService::isPrivate)) {
            String platform = platformKeyOf(channel, sender);
            // Meta fetches a short-lived signed URL; Telegram and Zalo Bot upload bytes read by key.
            boolean signedUrlChannel = sender.supportsPrivateImages()
                    && (ChannelMessageIds.FACEBOOK.equals(platform) || ChannelMessageIds.INSTAGRAM.equals(platform));
            boolean byteChannel = sender.supportsPrivateAttachmentBytes();
            if (!(signedUrlChannel || byteChannel)
                    || channel.getTenantId() == null || !channel.getTenantId().equals(conversation.getTenantId())
                    || !channel.getTenantId().equals(event.getTenantId())
                    || !"AGENT".equals(event.getSenderType())) {
                throw new ChannelApiException("Private attachment has an invalid delivery scope.", 403, null);
            }
            String tenant = channel.getTenantId();
            // The event must match the stored agent message before any private object is read or signed.
            privateChatAttachments.verify(tenant, event.getConversationId(), messageId, event.getAttachments());
        }
        if (event.getAttachments().stream().anyMatch(PrivateChatAttachmentService::isPrivate)
                && sender.supportsPrivateImages() && !sender.supportsPrivateAttachmentBytes()) {
            String platform = platformKeyOf(channel, sender);
            String tenant = channel.getTenantId();
            sender.sendPrivateImages(channel, recipientId,
                    shouldSendText ? event.getContent() : null, resolveReplyToPlatformMessageId(event, channel, sender),
                    event.getAttachments(), deliveryTracker.sentParts(messageId),
                    attachment -> privateChatAttachments.sign(tenant, attachment),
                    (count, mid) -> {
                        privateChatAttachments.rememberPrivatePart(tenant, event.getConversationId(), messageId,
                                ChannelMessageIds.build(platform, channel.getId(), mid));
                        deliveryTracker.markPartSent(messageId, count);
                    });
            deliveryTracker.markSent(messageId, channel, recipientId);
            statusNotifier.delivered(messageId);
            return;
        }
        if (hasAttachments && !sender.supportsAttachments()) {
            if (!shouldSendText) {
                skip(event, messageId, CampaignFailureCode.DELIVERY_FAILED, "Chưa hỗ trợ gửi file đính kèm ra " + sender.displayName());
                return;
            }
            hasAttachments = false;
        }

        String platformMessageId = null;
        String replyToPlatformMessageId = resolveReplyToPlatformMessageId(event, channel, sender);
        if (hasAttachments && (channel.getChannelType() == ChannelType.TELEGRAM
                || channel.getChannelType() == ChannelType.ZALO_BOT)
                && event.getAttachments().stream().anyMatch(a -> a != null && a.getKnowledgeMediaRef() != null)) {
            deliverKnowledgeMedia(event, messageId, channel, sender, recipientId, shouldSendText,
                    replyToPlatformMessageId);
            return;
        }
        if (shouldSendText && hasAttachments && sender.supportsCaption(event.getContent(), event.getAttachments())) {
            platformMessageId = sender.sendAttachmentsWithCaption(channel, recipientId, event.getAttachments(),
                    event.getContent(), deliveryTracker.sentParts(messageId),
                    sentAttachments -> deliveryTracker.markPartSent(messageId, sentAttachments));
            shouldSendText = false;
            hasAttachments = false;
        }
        if (shouldSendText) {
            platformMessageId = sender.sendText(channel, recipientId, event.getContent(),
                    deliveryTracker.sentParts(messageId),
                    sentParts -> deliveryTracker.markPartSent(messageId, sentParts),
                    replyToPlatformMessageId);
        }
        if (hasAttachments) {
            String attachmentPlatformMessageId = sender.sendAttachments(channel, recipientId, event.getAttachments(),
                    shouldSendText ? 0 : deliveryTracker.sentParts(messageId),
                    sentAttachments -> deliveryTracker.markPartSent(messageId, sentAttachments));
            if (platformMessageId == null || platformMessageId.isBlank()) {
                platformMessageId = attachmentPlatformMessageId;
            }
        }

        rememberPlatformMessageId(messageId, channel, sender, platformMessageId);
        deliveryTracker.markSent(messageId, channel, recipientId);
        statusNotifier.delivered(messageId);
    }

    private void deliverKnowledgeMedia(MessageCreatedEvent event, String messageId, TenantChannel channel,
            ChatChannelSender sender, String recipientId, boolean hasText, String replyTo) {
        if (channel.getTenantId() == null || !channel.getTenantId().equals(event.getTenantId())) {
            skip(event, messageId, CampaignFailureCode.DELIVERY_FAILED, "Invalid Knowledge media delivery scope.");
            return;
        }
        var progress = deliveryTracker.mediaProgress(messageId).orElse(null);
        if (progress == null) {
            skip(event, messageId, CampaignFailureCode.DELIVERY_FAILED,
                    "Legacy Knowledge delivery progress is ambiguous; send a new reply instead of replaying it.");
            return;
        }

        List<MessageAttachmentEvent> attachments = event.getAttachments();
        String text = event.getContent();
        String platformRef = null;
        if (hasText && progress.textParts() == 0 && sender.supportsCaption(text, attachments)
                && attachments.size() == 1) {
            // An acknowledged single attachment already includes the whole caption.
            if (progress.attachments() == 0) {
                try {
                    platformRef = sender.sendAttachmentsWithCaption(channel, recipientId, attachments, text, 0,
                            count -> deliveryTracker.markAttachmentSent(messageId, count));
                } catch (MediaTransferException ex) {
                    sendKnowledgeTextFallback(messageId, channel, sender, recipientId, text, replyTo, ex);
                    throw ex;
                } catch (ZaloBotApiException ex) {
                    Integer code = ex.getZaloErrorCode();
                    if (code == null || code == 408) {
                        // The upload might have succeeded. Do not send a separate copy of the caption.
                        skip(event, messageId, CampaignFailureCode.DELIVERY_FAILED,
                                "Zalo did not confirm delivery of the captioned Knowledge attachment.");
                        return;
                    }
                    if (code == 424 || code == 431 || code == 432 || code == 433) {
                        sendKnowledgeTextFallback(messageId, channel, sender, recipientId, text, replyTo, ex);
                    }
                    throw ex;
                }
            }
        } else {
            if (hasText) {
                platformRef = sender.sendText(channel, recipientId, text, progress.textParts(),
                        count -> deliveryTracker.markTextPartSent(messageId, count), replyTo);
                rememberPlatformMessageId(messageId, channel, sender, platformRef);
            }
            String attachmentRef = sender.sendAttachments(channel, recipientId, attachments, progress.attachments(),
                    count -> deliveryTracker.markAttachmentSent(messageId, count));
            // Text reference was already persisted before the photo upload. Do not replace it on retry.
            platformRef = !hasText ? attachmentRef : null;
        }
        rememberPlatformMessageId(messageId, channel, sender, platformRef);
        deliveryTracker.markSent(messageId, channel, recipientId);
        statusNotifier.delivered(messageId);
    }

    private void sendKnowledgeTextFallback(String messageId, TenantChannel channel, ChatChannelSender sender,
            String recipientId, String text, String replyTo, RuntimeException mediaError) {
        String ref = sender.sendText(channel, recipientId, text, 0,
                count -> deliveryTracker.markTextPartSent(messageId, count), replyTo);
        rememberPlatformMessageId(messageId, channel, sender, ref);
        log.warn("Knowledge attachment failed; sent text separately messageId={} channel={} cause={}",
                messageId, sender.displayName(), mediaError.getClass().getSimpleName());
    }

    static String unsupportedAgentAttachments(String platform, List<MessageAttachmentEvent> attachments) {
        if (ChannelMessageIds.INSTAGRAM.equals(platform) && attachments.stream().anyMatch(attachment -> {
            if (attachment == null) return true;
            String mime = attachment.getMimeType();
            // Older messages may have only a name. Never normalize private types here.
            if (!PrivateChatAttachmentService.isPrivate(attachment) && (mime == null || mime.isBlank())) {
                mime = ChatUploadPolicy.resolveMime(attachment.getFileName(), mime);
            }
            return !ChatUploadPolicy.supportsInstagramAttachment(mime);
        })) return "Instagram does not support this attachment type.";
        if (ChannelMessageIds.ZALO_BOT.equals(platform) && attachments.stream().anyMatch(attachment ->
                attachment == null || !ZaloBotService.supportsAttachment(
                        attachment.getFileName(), attachment.getMimeType()))) {
            return "Zalo does not support this attachment type.";
        }
        return null;
    }

    private String resolveReplyToPlatformMessageId(MessageCreatedEvent event, TenantChannel channel,
            ChatChannelSender sender) {
        String platformKey = platformKeyOf(channel, sender);
        if (event == null || event.getReply() == null || platformKey == null) {
            return null;
        }

        String originalMessageId = event.getReply().getOriginalMessageId();
        if (originalMessageId == null || originalMessageId.isBlank()) {
            return null;
        }

        try {
            Map<String, Object> originalMessage = extractDataMap(messageClient.getMessageById(originalMessageId));
            String channelMessageId = stringValue(originalMessage.get("channel_message_id"));
            return ChannelMessageIds.parse(platformKey, channel.getId(), channelMessageId).orElse(null);
        } catch (Exception ex) {
            log.warn("Không lấy được tin gốc để reply ra {} cho messageId={}: {}",
                    sender.displayName(), originalMessageId, ex.getMessage());
        }
        return null;
    }

    private void rememberPlatformMessageId(String messageId, TenantChannel channel, ChatChannelSender sender,
            String platformMessageId) {
        String platformKey = platformKeyOf(channel, sender);
        if (platformKey == null || platformMessageId == null || platformMessageId.isBlank()) {
            return;
        }
        try {
            String channelMessageId = ChannelMessageIds.build(platformKey, channel.getId(), platformMessageId);
            messageClient.updateChannelMessageId(messageId, Map.of("channel_message_id", channelMessageId));
        } catch (Exception ex) {
            log.warn("Không cập nhật được channel_message_id ({}) cho messageId={}: {}",
                    sender.displayName(), messageId, ex.getMessage());
        }
    }

    private String platformKeyOf(TenantChannel channel, ChatChannelSender sender) {
        if (channel == null) {
            return null;
        }
        String declared = sender != null ? sender.platformKey() : null;
        return declared != null ? declared : ChannelMessageIds.platformKeyOf(channel.getChannelType());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractDataMap(Map<String, Object> response) {
        if (response == null) {
            return Map.of();
        }
        Object data = response.get("data");
        if (data instanceof Map<?, ?> dataMap) {
            return (Map<String, Object>) dataMap;
        }
        return response;
    }

    private String stringValue(Object value) {
        return value != null ? String.valueOf(value) : null;
    }

    private boolean isAttachmentOnlyPlaceholder(String content, boolean hasAttachments) {
        if (!hasAttachments || content == null) {
            return false;
        }
        String trimmed = content.trim();
        return trimmed.equalsIgnoreCase("[Image]")
                || trimmed.equalsIgnoreCase("[File]")
                || trimmed.equalsIgnoreCase("[Video]")
                || trimmed.equalsIgnoreCase("[Audio]")
                || trimmed.matches("^\\[[0-9]+ images]$")
                || trimmed.matches("^\\[[0-9]+ attachments]$")
                || trimmed.matches("^\\[File: .+]$");
    }

    private void skip(MessageCreatedEvent event, String messageId, CampaignFailureCode code, String reason) {
        deliveryTracker.markSkipped(messageId, reason);
        statusNotifier.failed(messageId);
        campaignDeliveryReporter.failed(event, code, reason);
    }

    private String resolveRecipient(String messageId, String conversationId,
            ConversationDetailResponse conversation, TenantChannel channel, ChatChannelSender sender) {
        return resolveRecipient(null, messageId, conversationId, conversation, channel, sender);
    }

    private String resolveRecipient(MessageCreatedEvent event, String messageId, String conversationId,
            ConversationDetailResponse conversation, TenantChannel channel, ChatChannelSender sender) {
        Optional<ChannelConversationBinding> binding = bindingRepository.findWithChannel(conversationId);
        if (binding.isPresent()) {
            String boundChannelId = binding.get().getChannel().getId();
            if (!channel.getId().equals(boundChannelId)) {
                log.error(
                        "Bỏ qua gửi tin {}: binding của conversation {} trỏ sang kênh {} nhưng conversation thuộc kênh {}",
                        messageId, conversationId, boundChannelId, channel.getId());
                skip(event, messageId, CampaignFailureCode.CHANNEL_UNAVAILABLE, "Binding hội thoại trỏ sang kênh khác");
                return null;
            }
            return binding.get().getExternalChatId();
        }

        String channelName = sender.displayName();
        List<String> identities = identitiesOf(conversation, channel);
        if (identities.isEmpty()) {
            log.warn("Contact {} chưa có định danh {}, không gửi được tin", conversation.getContactId(), channelName);
            skip(event, messageId, CampaignFailureCode.NO_CHANNEL_IDENTITY, "Contact chưa có định danh " + channelName);
            return null;
        }
        if (identities.size() > 1) {
            log.warn("Contact {} có {} định danh {}, không xác định được người nhận của conversation {}",
                    conversation.getContactId(), identities.size(), channelName, conversationId);
            skip(event, messageId, CampaignFailureCode.MULTIPLE_CHANNEL_IDENTITIES, "Contact có nhiều định danh " + channelName + ", không xác định được người nhận");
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
