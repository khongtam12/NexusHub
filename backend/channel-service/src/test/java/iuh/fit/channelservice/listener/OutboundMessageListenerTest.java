package iuh.fit.channelservice.listener;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.dto.response.ApiResponse;
import iuh.fit.channelservice.dto.response.ContactChannelResponse;
import iuh.fit.channelservice.dto.response.ConversationDetailResponse;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.service.TelegramService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.connection.DefaultMessage;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OutboundMessageListenerTest {

    private static final String CONVERSATION_ID = "conv-1";
    private static final String CHANNEL_ID = "channel-1";
    private static final String TENANT_ID = "tenant-1";
    private static final String CONTACT_ID = "contact-1";

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Mock
    private ConversationClient conversationClient;
    @Mock
    private ContactClient contactClient;
    @Mock
    private TenantChannelRepository tenantChannelRepository;
    @Mock
    private TelegramService telegramService;

    private OutboundMessageListener listener() {
        return new OutboundMessageListener(objectMapper, conversationClient, contactClient,
                tenantChannelRepository, telegramService);
    }

    private DefaultMessage event(String senderType, boolean internal, String content) {
        String json = """
                {"messageId":"m1","conversationId":"%s","tenantId":"%s","content":"%s",
                 "senderType":"%s","senderId":"agent-1","isInternal":%s}
                """.formatted(CONVERSATION_ID, TENANT_ID, content, senderType, internal);
        return new DefaultMessage("conversation:last-message-topic".getBytes(StandardCharsets.UTF_8),
                json.getBytes(StandardCharsets.UTF_8));
    }

    private void stubTelegramConversation() {
        ConversationDetailResponse conversation = ConversationDetailResponse.builder()
                .id(CONVERSATION_ID)
                .tenantId(TENANT_ID)
                .contactId(CONTACT_ID)
                .channelType("TELEGRAM")
                .channelId(CHANNEL_ID)
                .build();
        when(conversationClient.getConversationById(CONVERSATION_ID))
                .thenReturn(ApiResponse.<ConversationDetailResponse>builder().status(200).data(conversation).build());

        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(TenantChannel.builder()
                .id(CHANNEL_ID)
                .tenantId(TENANT_ID)
                .channelType(ChannelType.TELEGRAM)
                .isActive(true)
                .build()));

        when(contactClient.getContactChannels(CONTACT_ID, TENANT_ID)).thenReturn(List.of(
                ContactChannelResponse.builder().channelType("WEB_WIDGET").externalUserId("guest-abc").build(),
                ContactChannelResponse.builder().channelType("TELEGRAM").externalUserId("555").build()));
    }

    @Test
    void guiTinNhanCuaAgentRaTelegram() {
        stubTelegramConversation();

        listener().onMessage(event("AGENT", false, "Chào bạn"), null);

        verify(telegramService).sendOutboundText(any(TenantChannel.class), eq("555"), eq("Chào bạn"));
    }

    @Test
    void boQuaTinNhanCuaKhach() {
        listener().onMessage(event("CUSTOMER", false, "hello"), null);

        verifyNoInteractions(conversationClient);
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString());
    }

    @Test
    void boQuaGhiChuNoiBoDeKhongLoRaKhachHang() {
        listener().onMessage(event("AGENT", true, "khách này khó tính"), null);

        verifyNoInteractions(conversationClient);
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString());
    }

    @Test
    void boQuaKhiConversationChuaGanChannelId() {
        ConversationDetailResponse conversation = ConversationDetailResponse.builder()
                .id(CONVERSATION_ID)
                .tenantId(TENANT_ID)
                .contactId(CONTACT_ID)
                .channelType("TELEGRAM")
                .build();
        when(conversationClient.getConversationById(CONVERSATION_ID))
                .thenReturn(ApiResponse.<ConversationDetailResponse>builder().status(200).data(conversation).build());

        listener().onMessage(event("AGENT", false, "Chào bạn"), null);

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString());
    }

    @Test
    void boQuaKhiKenhKhongPhaiTelegram() {
        ConversationDetailResponse conversation = ConversationDetailResponse.builder()
                .id(CONVERSATION_ID)
                .tenantId(TENANT_ID)
                .contactId(CONTACT_ID)
                .channelType("WEB_WIDGET")
                .channelId(CHANNEL_ID)
                .build();
        when(conversationClient.getConversationById(CONVERSATION_ID))
                .thenReturn(ApiResponse.<ConversationDetailResponse>builder().status(200).data(conversation).build());
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(TenantChannel.builder()
                .id(CHANNEL_ID)
                .channelType(ChannelType.WEB_WIDGET)
                .isActive(true)
                .build()));

        listener().onMessage(event("AGENT", false, "Chào bạn"), null);

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString());
    }

    @Test
    void loiKhiGuiKhongDuocNemRaNgoaiDeListenerKhongChet() {
        stubTelegramConversation();
        org.mockito.Mockito.doThrow(new RuntimeException("Telegram down"))
                .when(telegramService).sendOutboundText(any(), anyString(), anyString());

        listener().onMessage(event("AGENT", false, "Chào bạn"), null);
    }
}
