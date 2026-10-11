package iuh.fit.channelservice.inbound;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.dto.chat.ChatParticipant;
import iuh.fit.channelservice.dto.chat.InboundAttachment;
import iuh.fit.channelservice.dto.chat.InboundChatMessage;
import iuh.fit.channelservice.dto.chat.InboundReaction;
import iuh.fit.channelservice.dto.chat.MediaStorageRequest;
import iuh.fit.channelservice.dto.chat.StoredMedia;
import iuh.fit.channelservice.dto.request.CreateGuestContactRequest;
import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import iuh.fit.channelservice.exception.MediaTooLargeException;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelConversationBindingRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.service.ChannelDeliveryTracker;
import iuh.fit.channelservice.service.ChannelMediaStorage;
import iuh.fit.channelservice.util.ChannelMessageIds;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChatInboundPipeline {

    public static final String UPLOAD_READY = "READY";
    public static final String UPLOAD_FAILED = "FAILED";

    private static final String CONFIG_LAST_INBOUND_ERROR = "lastInboundError";
    private static final String CONFIG_LAST_INBOUND_ERROR_AT = "lastInboundErrorAt";
    private static final String GENERIC_UPLOAD_ERROR = "Không thể lưu tệp đính kèm.";
    private static final long BYTES_PER_MB = 1024L * 1024L;

    private final ContactClient contactClient;
    private final ConversationClient conversationClient;
    private final MessageClient messageClient;
    private final ChannelDeliveryTracker deliveryTracker;
    private final ChannelConversationBindingRepository bindingRepository;
    private final TenantChannelRepository tenantChannelRepository;
    private final ChannelMediaStorage mediaStorage;

    public String accept(InboundChatMessage message) {
        TenantChannel channel = message.getChannel();
        String eventId = message.getExternalEventId();
        if (!deliveryTracker.claimInboundEvent(channel.getId(), eventId)) {
            return null;
        }
        try {
            return persistMessage(message);
        } catch (RuntimeException ex) {
            deliveryTracker.releaseInboundEvent(channel.getId(), eventId);
            throw ex;
        }
    }

    public void accept(InboundReaction reaction) {
        TenantChannel channel = reaction.getChannel();
        String eventId = reaction.getExternalEventId();
        if (!deliveryTracker.claimInboundEvent(channel.getId(), eventId)) {
            return;
        }
        try {
            persistReaction(reaction);
        } catch (RuntimeException ex) {
            deliveryTracker.releaseInboundEvent(channel.getId(), eventId);
            throw ex;
        }
    }

    private String persistMessage(InboundChatMessage message) {
        TenantChannel channel = message.getChannel();
        ChatParticipant participant = message.getParticipant();
        String contactId = resolveContact(channel, participant);
        String conversationId = conversationClient.getOrCreateActiveConversation(
                contactId,
                channel.getChannelType().name(),
                channel.getTenantId(),
                channel.getId());
        bindingRepository.upsert(conversationId, channel.getId(),
                firstNonBlank(message.getExternalChatId(), participant.getExternalUserId()),
                participant.getExternalUserId());

        List<Map<String, Object>> attachments = toAttachmentMaps(message);
        SaveMessageRequest request = SaveMessageRequest.builder()
                .conversationId(conversationId)
                .tenantId(channel.getTenantId())
                .senderId(contactId)
                .senderName(participant.getDisplayName())
                .senderType("CUSTOMER")
                .direction("INBOUND")
                .messageType(attachments.isEmpty() ? "TEXT" : "MEDIA")
                .content(resolveContent(message))
                .channelMessageId(channelMessageIdOf(message.getPlatformKey(), channel, message.getPlatformRef()))
                .payload(message.getPayload() == null || message.getPayload().isEmpty()
                        ? null : new HashMap<>(message.getPayload()))
                .reply(resolveReply(message))
                .attachments(attachments.isEmpty() ? null : attachments)
                .build();
        String messageId = extractString(extractDataMap(messageClient.saveMessage(request)), "id");

        log.info("Saved inbound chat message platform={} channelId={} conversationId={} messageId={} ref={}",
                message.getPlatformKey(), channel.getId(), conversationId, messageId, message.getPlatformRef());
        clearInboundFailure(channel);
        return messageId;
    }

    private void persistReaction(InboundReaction reaction) {
        TenantChannel channel = reaction.getChannel();
        String targetChannelMessageId = channelMessageIdOf(reaction.getPlatformKey(), channel,
                reaction.getTargetPlatformRef());
        String originalMessageId = targetChannelMessageId == null ? null
                : extractString(findMessageByChannelMessageId(channel.getTenantId(), targetChannelMessageId), "id");
        if (originalMessageId == null) {
            log.warn("Ignoring inbound reaction without a known target platform={} channelId={} ref={}",
                    reaction.getPlatformKey(), channel.getId(), reaction.getTargetPlatformRef());
            return;
        }

        ChatParticipant participant = reaction.getParticipant();
        String contactId = resolveContact(channel, participant);
        for (String emoji : reaction.getRemoved()) {
            messageClient.setReaction(originalMessageId, reactionRequest(contactId, participant, emoji, "unreact"));
        }
        for (String emoji : reaction.getAdded()) {
            messageClient.setReaction(originalMessageId, reactionRequest(contactId, participant, emoji, "react"));
        }

        log.info("Applied inbound reaction platform={} channelId={} messageId={} added={} removed={}",
                reaction.getPlatformKey(), channel.getId(), originalMessageId, reaction.getAdded(),
                reaction.getRemoved());
        clearInboundFailure(channel);
    }

    private String resolveContact(TenantChannel channel, ChatParticipant participant) {
        Map<String, Object> attributes = participant.getContactAttributes();
        return contactClient.getOrCreateGuestContact(CreateGuestContactRequest.builder()
                .tenantId(channel.getTenantId())
                .guestId(participant.getGuestId())
                .name(participant.getDisplayName())
                .channelType(channel.getChannelType().name())
                .avatarUrl(participant.getAvatarUrl())
                .customAttributes(attributes == null || attributes.isEmpty() ? null : new HashMap<>(attributes))
                .build());
    }

    private Map<String, Object> reactionRequest(String contactId, ChatParticipant participant, String emoji,
            String action) {
        Map<String, Object> request = new HashMap<>();
        request.put("emoji", emoji);
        request.put("user_id", contactId);
        request.put("user_name", participant.getDisplayName());
        if (participant.getAvatarUrl() != null) {
            request.put("user_avatar", participant.getAvatarUrl());
        }
        request.put("action", action);
        return request;
    }

    private String resolveContent(InboundChatMessage message) {
        if (message.getText() != null && !message.getText().isBlank()) {
            return message.getText();
        }
        return message.getFallbackContent() != null ? message.getFallbackContent() : "";
    }

    private List<Map<String, Object>> toAttachmentMaps(InboundChatMessage message) {
        List<InboundAttachment> attachments = message.getAttachments();
        if (attachments == null || attachments.isEmpty()) {
            return List.of();
        }
        TenantChannel channel = message.getChannel();
        String refForId = firstNonBlank(message.getPlatformRef(), "unknown");
        List<Map<String, Object>> mapped = new ArrayList<>();
        for (int i = 0; i < attachments.size(); i++) {
            InboundAttachment attachment = attachments.get(i);
            if (attachment == null) {
                continue;
            }
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("id", message.getPlatformKey() + ":" + refForId + ":" + i);
            values.put("file_name", firstNonBlank(attachment.getFileName(), ""));
            values.put("file_url", firstNonBlank(attachment.getDisplayUrl(), ""));
            values.put("mime_type", firstNonBlank(attachment.getMimeType(), "application/octet-stream"));
            values.put("file_size_byte", attachment.getSizeHint() != null ? attachment.getSizeHint() : 0L);
            values.put("storage_key", "");
            values.put("content_id", "");
            values.put("disposition", "attachment");
            values.put("inline", false);
            values.put("attachment_kind", attachment.getKind() != null ? attachment.getKind().value() : "file");
            if (attachment.getExtraFields() != null) {
                values.putAll(attachment.getExtraFields());
            }
            if (attachment.isPersist() && attachment.getSource() != null) {
                persistMedia(message, channel, attachment, values);
            }
            mapped.add(values);
        }
        return mapped;
    }

    private void persistMedia(InboundChatMessage message, TenantChannel channel, InboundAttachment attachment,
            Map<String, Object> values) {
        try {
            StoredMedia stored = mediaStorage.store(attachment.getSource(), new MediaStorageRequest(
                    message.getPlatformKey(), channel.getTenantId(), channel.getId(),
                    firstNonBlank(message.getPlatformRef(), "unknown"), attachment.getFileName(),
                    attachment.getMimeType()));
            values.put("file_url", stored.fileUrl());
            values.put("storage_key", stored.storageKey());
            values.put("mime_type", stored.mimeType());
            values.put("file_size_byte", stored.size());
            values.put("upload_status", UPLOAD_READY);
        } catch (RuntimeException ex) {
            values.put("file_url", "");
            values.put("upload_status", UPLOAD_FAILED);
            values.put("upload_error", uploadErrorMessage(ex));
            log.warn("Could not persist inbound media platform={} channelId={} ref={}: {}",
                    message.getPlatformKey(), channel.getId(), message.getPlatformRef(), ex.getMessage());
        }
    }

    static String uploadErrorMessage(RuntimeException ex) {
        if (ex instanceof MediaTooLargeException tooLarge) {
            long megabytes = Math.max(1, tooLarge.getMaxBytes() / BYTES_PER_MB);
            return "Tệp vượt quá " + megabytes + "MB nên không tải về được.";
        }
        return GENERIC_UPLOAD_ERROR;
    }

    private Map<String, Object> resolveReply(InboundChatMessage message) {
        String replyChannelMessageId = channelMessageIdOf(message.getPlatformKey(), message.getChannel(),
                message.getReplyToPlatformRef());
        if (replyChannelMessageId == null) {
            return null;
        }
        Map<String, Object> original = findMessageByChannelMessageId(message.getChannel().getTenantId(),
                replyChannelMessageId);
        String originalMessageId = extractString(original, "id");
        if (originalMessageId == null) {
            log.warn("Could not map inbound reply platform={} channelId={} ref={}", message.getPlatformKey(),
                    message.getChannel().getId(), message.getReplyToPlatformRef());
            return null;
        }
        Map<String, Object> reply = new HashMap<>();
        reply.put("original_message_id", originalMessageId);
        reply.put("sender_id", firstNonBlank(extractString(original, "sender_id"), ""));
        reply.put("sender_name", firstNonBlank(extractString(original, "sender_name"), ""));
        reply.put("message_type", firstNonBlank(extractString(original, "message_type"), "TEXT"));
        reply.put("content", firstNonBlank(extractString(original, "content"), ""));
        Object attachments = original.get("attachments");
        reply.put("attachments", attachments instanceof List<?> ? attachments : List.of());
        return reply;
    }

    private String channelMessageIdOf(String platformKey, TenantChannel channel, String platformRef) {
        if (platformKey == null || platformKey.isBlank() || platformRef == null || platformRef.isBlank()) {
            return null;
        }
        return ChannelMessageIds.build(platformKey, channel.getId(), platformRef);
    }

    private Map<String, Object> findMessageByChannelMessageId(String tenantId, String channelMessageId) {
        try {
            return extractDataMap(messageClient.getMessageByChannelMessageId(tenantId, channelMessageId));
        } catch (Exception ex) {
            log.warn("Could not find message by channelMessageId={}: {}", channelMessageId, ex.getMessage());
            return Map.of();
        }
    }

    private void clearInboundFailure(TenantChannel channel) {
        Map<String, Object> config = channel.getConfig();
        if (config == null || (!config.containsKey(CONFIG_LAST_INBOUND_ERROR)
                && !config.containsKey(CONFIG_LAST_INBOUND_ERROR_AT))) {
            return;
        }
        tenantChannelRepository.clearInboundError(channel.getId());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> extractDataMap(Map<String, Object> response) {
        if (response == null) {
            return Map.of();
        }
        Object data = response.get("data");
        if (data instanceof Map<?, ?> dataMap) {
            return (Map<String, Object>) dataMap;
        }
        return response;
    }

    private static String extractString(Map<String, Object> values, String key) {
        if (values == null) {
            return null;
        }
        Object value = values.get(key);
        return value != null ? String.valueOf(value) : null;
    }

    private static String firstNonBlank(String value, String fallback) {
        return value != null && !value.isBlank() ? value : fallback;
    }
}
