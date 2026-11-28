package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.StorageClient;
import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.request.WidgetMessageRequest;
import iuh.fit.channelservice.dto.request.WidgetPresignedUrlRequest;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WidgetPublicServiceTest {

    private static final String CHANNEL_ID = "channel-1";

    @Mock
    private TenantChannelRepository tenantChannelRepository;
    @Mock
    private ContactClient contactClient;
    @Mock
    private ConversationClient conversationClient;
    @Mock
    private MessageClient messageClient;
    @Mock
    private InboundMessageOutboxService inboundMessageOutboxService;
    @Mock
    private InboundOutboxFeatureFlags inboundOutboxFeatureFlags;
    @Mock
    private WorkspaceClient workspaceClient;
    @Mock
    private StorageClient storageClient;
    @Mock
    private TenantStatusGuard tenantStatusGuard;
    @Mock
    private iuh.fit.channelservice.client.InboxAvailabilityClient inboxAvailabilityClient;

    @InjectMocks
    private WidgetPublicService widgetPublicService;

    private TenantChannel channelOfType(ChannelType type) {
        Map<String, Object> config = new HashMap<>();
        config.put(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEtoken");
        return TenantChannel.builder()
                .id(CHANNEL_ID)
                .tenantId("tenant-1")
                .channelType(type)
                .displayName("Kênh")
                .config(config)
                .isActive(true)
                .build();
    }

    @Test
    void khongCoiKenhTelegramLaKenhWidgetKhiNhanTinNhan() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(channelOfType(ChannelType.TELEGRAM)));

        assertThatThrownBy(() -> widgetPublicService.processWidgetMessage(WidgetMessageRequest.builder()
                .channelId(CHANNEL_ID)
                .guestId("guest-1")
                .content("tin giả mạo")
                .build()))
                .isInstanceOf(IllegalArgumentException.class);

        verify(contactClient, never()).getOrCreateGuestContact(any());
        verify(messageClient, never()).saveMessage(any());
    }

    @Test
    void khongTraLichSuTinNhanCuaKenhTelegramQuaEndpointWidget() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(channelOfType(ChannelType.TELEGRAM)));

        assertThatThrownBy(() -> widgetPublicService.getWidgetMessages(CHANNEL_ID, "guest-1", 20, null))
                .isInstanceOf(IllegalArgumentException.class);

        verify(messageClient, never()).getConversationMessagesByContact(any(), any(), any());
    }

    @Test

    void toggleReaction_chuyenUserIdCamelCaseVaTraKetQuaChoWidget() {
        Map<String, Object> request = new HashMap<>();
        request.put("emoji", "👍");
        request.put("userId", "guest-1");
        Map<String, Object> response = Map.of("data", Map.of("reactions", java.util.List.of(Map.of(
                "emoji", "👍",
                "user_id", "guest-1"))));
        when(messageClient.toggleReaction("message-1", request)).thenReturn(response);

        Map<String, Object> result = widgetPublicService.toggleReaction("message-1", request);

        assertThat(request).containsEntry("user_id", "guest-1");
        assertThat(result).isSameAs(response);
    }

    void tenantBiKhoaChanGuiTinNhanQuaWidget() {
        when(tenantChannelRepository.findById(CHANNEL_ID))
                .thenReturn(Optional.of(channelOfType(ChannelType.WEB_WIDGET)));
        when(tenantStatusGuard.isTenantActive("tenant-1")).thenReturn(false);

        assertThatThrownBy(() -> widgetPublicService.processWidgetMessage(WidgetMessageRequest.builder()
                .channelId(CHANNEL_ID)
                .guestId("guest-1")
                .content("xin chao")
                .build()))
                .isInstanceOf(IllegalStateException.class);

        verify(contactClient, never()).getOrCreateGuestContact(any());
        verify(messageClient, never()).saveMessage(any());
    }

    @Test
    void tenantBiKhoaChanDocLichSuTinNhanQuaWidget() {
        when(tenantChannelRepository.findById(CHANNEL_ID))
                .thenReturn(Optional.of(channelOfType(ChannelType.WEB_WIDGET)));
        when(tenantStatusGuard.isTenantActive("tenant-1")).thenReturn(false);

        assertThatThrownBy(() -> widgetPublicService.getWidgetMessages(CHANNEL_ID, "guest-1", 20, null))
                .isInstanceOf(IllegalStateException.class);

        verify(messageClient, never()).getConversationMessagesByContact(any(), any(), any());
    }

    @Test
    void tenantBiKhoaChanXinPresignedUrlQuaWidget() {
        when(tenantChannelRepository.findById(CHANNEL_ID))
                .thenReturn(Optional.of(channelOfType(ChannelType.WEB_WIDGET)));
        when(tenantStatusGuard.isTenantActive("tenant-1")).thenReturn(false);

        assertThatThrownBy(() -> widgetPublicService.generateWidgetPresignedUrl(WidgetPresignedUrlRequest.builder()
                .channelId(CHANNEL_ID)
                .fileName("anh.png")
                .fileSize(1024L)
                .contentType("image/png")
                .build()))
                .isInstanceOf(IllegalStateException.class);

        verify(storageClient, never()).getPresignedUrl(any(), any());
    }

    @Test
    void tenantActiveKhongBiChanBoiTenantStatusGuard() {
        when(tenantChannelRepository.findById(CHANNEL_ID))
                .thenReturn(Optional.of(channelOfType(ChannelType.WEB_WIDGET)));
        when(tenantStatusGuard.isTenantActive("tenant-1")).thenReturn(true);
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-1");
        when(conversationClient.getOrCreateActiveConversation(any(), any(), any(), any())).thenReturn("conv-1");
        when(messageClient.saveMessage(any())).thenReturn(new HashMap<>());

        widgetPublicService.processWidgetMessage(WidgetMessageRequest.builder()
                .channelId(CHANNEL_ID)
                .guestId("guest-1")
                .content("xin chao")
                .build());

        verify(contactClient).getOrCreateGuestContact(any());
        ArgumentCaptor<iuh.fit.channelservice.dto.request.SaveMessageRequest> message =
                ArgumentCaptor.forClass(iuh.fit.channelservice.dto.request.SaveMessageRequest.class);
        verify(messageClient).saveMessage(message.capture());
        assertThat(message.getValue().getSentAt()).isNotNull();

    }

    @Test
    void tinWidgetChuyenEmailKhachSangContact() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(channelOfType(ChannelType.WEB_WIDGET)));
        when(tenantStatusGuard.isTenantActive("tenant-1")).thenReturn(true);
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-1");
        when(conversationClient.getOrCreateActiveConversation(any(), any(), any(), any())).thenReturn("conv-1");

        widgetPublicService.processWidgetMessage(WidgetMessageRequest.builder()
                .channelId(CHANNEL_ID)
                .guestId("guest-1")
                .guestName("Lan")
                .guestEmail("Lan@Example.com")
                .content("xin chào")
                .build());

        org.mockito.ArgumentCaptor<iuh.fit.channelservice.dto.request.CreateGuestContactRequest> captor =
                org.mockito.ArgumentCaptor.forClass(iuh.fit.channelservice.dto.request.CreateGuestContactRequest.class);
        verify(contactClient).getOrCreateGuestContact(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("lan@example.com");
        assertThat(captor.getValue().getPhone()).isNull();
    }

    @Test
    void loiLayGioLamViecThiTraNull() {
        when(inboxAvailabilityClient.getChannelAvailability(CHANNEL_ID, "tenant-1"))
                .thenThrow(new IllegalStateException("conversation-service down"));

        assertThat(widgetPublicService.availability("tenant-1", CHANNEL_ID)).isNull();
    }
}
