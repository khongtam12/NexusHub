package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.dto.request.CreateGuestContactRequest;
import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import iuh.fit.channelservice.dto.request.WidgetMessageRequest;
import iuh.fit.channelservice.dto.response.WidgetMessageResponse;
import iuh.fit.channelservice.dto.response.WidgetMessageResponse;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Service
public class WidgetPublicService {

    private final TenantChannelRepository tenantChannelRepository;
    private final ContactClient contactClient;
    private final ConversationClient conversationClient;
    private final MessageClient messageClient;

    public WidgetPublicService(
            TenantChannelRepository tenantChannelRepository,
            ContactClient contactClient,
            ConversationClient conversationClient,
            MessageClient messageClient
    ) {
        this.tenantChannelRepository = tenantChannelRepository;
        this.contactClient = contactClient;
        this.conversationClient = conversationClient;
        this.messageClient = messageClient;
    }


    public WidgetMessageResponse processWidgetMessage(WidgetMessageRequest request) {

        TenantChannel channel = tenantChannelRepository.findById(request.getChannelId())
                .orElseThrow(() -> new IllegalArgumentException("Kênh kết nối không tồn tại"));

        if (!channel.isActive()) {
            throw new IllegalStateException("Kênh trò chuyện đang tạm ngưng hoạt động.");
        }


        String guestName = request.getGuestName() != null && !request.getGuestName().isBlank()
                ? request.getGuestName()
                : "Khách vãng lai";

        CreateGuestContactRequest contactReq = CreateGuestContactRequest.builder()
                .tenantId(channel.getTenantId())
                .guestId(request.getGuestId())
                .name(guestName)
                .channelType(channel.getChannelType())
                .build();
        String contactId = contactClient.getOrCreateGuestContact(contactReq);
        System.out.println("contactId: " + contactId);

        String conversationId = conversationClient.getOrCreateActiveConversation(
                contactId,
                channel.getChannelType().name()
        );

        SaveMessageRequest msgReq = SaveMessageRequest.builder()
                .conversationId(conversationId)
                .senderId(contactId)
                .senderName(guestName)
                .senderType("CUSTOMER")
                .direction("INBOUND")
                .messageType("TEXT")
                .content(request.getContent())
                .build();
        Map<String, Object> msgRes = messageClient.saveMessage(msgReq);


        return WidgetMessageResponse.builder()
                .conversationId(conversationId)
                .messageId(msgRes != null && msgRes.get("id") != null ? msgRes.get("id").toString() : "msg_" + System.currentTimeMillis())
                .content(request.getContent())
                .senderType("CUSTOMER")
                .sentAt(LocalDateTime.now().toString())
                .build();
    }

    public Map<String, Object> getWidgetMessages(String channelId, String guestId) {
        TenantChannel channel = tenantChannelRepository.findById(channelId)
                .orElseThrow(() -> new IllegalArgumentException("Kênh kết nối không tồn tại"));

        CreateGuestContactRequest contactReq = CreateGuestContactRequest.builder()
                .tenantId(channel.getTenantId())
                .guestId(guestId)
                .name("Khách vãng lai")
                .channelType(channel.getChannelType())
                .build();
        String contactId = contactClient.getOrCreateGuestContact(contactReq);

        String conversationId = conversationClient.getOrCreateActiveConversation(
                contactId,
                channel.getChannelType().name()
        );

        Map<String, Object> msgRes = messageClient.getConversationMessages(conversationId);
        Map<String, Object> responseMap = new HashMap<>();
        if (msgRes != null) {
            responseMap.putAll(msgRes);
        }
        responseMap.put("conversationId", conversationId);
        return responseMap;
    }
}
