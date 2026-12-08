package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.request.WidgetMessageRequest;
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
    private static final String MESSAGE_ID = "6b0c53ef5bc027e6ae570e5c";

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
    private TenantStatusGuard tenantStatusGuard;
    @Mock
    private iuh.fit.channelservice.client.InboxAvailabilityClient inboxAvailabilityClient;
    @Mock
    private WidgetAttachmentService attachmentService;
    @Mock
    private WidgetOrderIdentity identities;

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

    private void stubWidgetConversation() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(channelOfType(ChannelType.WEB_WIDGET)));
        when(tenantStatusGuard.isTenantActive("tenant-1")).thenReturn(true);
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-1");
        when(conversationClient.getOrCreateActiveConversation("contact-1", "WEB_WIDGET", "tenant-1", CHANNEL_ID))
                .thenReturn("conv-1");
    }

    @Test
    void socketTicketBindsCanonicalOriginAndRejectsOtherOrigins() {
        stubWidgetConversation();
        var widget = channelOfType(ChannelType.WEB_WIDGET);
        widget.getConfig().put("domain", "https://shop.example.com");
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(widget));
        var access = new WidgetOrderIdentity.Access("guest-1", "", "", 0);
        when(identities.saveGrant("ws", access, "tenant-1", CHANNEL_ID, "conv-1",
                "https://shop.example.com", "", 30)).thenReturn("ticket");

        assertThatThrownBy(() -> widgetPublicService.socketTicket(CHANNEL_ID, "https://other.example.com", access))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("403");
        assertThat(widgetPublicService.socketTicket(CHANNEL_ID, "https://SHOP.example.com:443", access))
                .isEqualTo("ticket");
    }

    @Test
    void toggleReactionUsesVerifiedGuestIdentity() {
        stubWidgetConversation();
        var access = new WidgetOrderIdentity.Access("guest-1", "", "", 0);
        when(messageClient.getMessageById(MESSAGE_ID)).thenReturn(Map.of("data", Map.of("conversation_id", "conv-1")));
        Map<String, Object> request = Map.of("emoji", "👍", "user_id", "guest-1", "user_name", "Khách",
                "sender_type", "CUSTOMER", "source", "widget");
        Map<String, Object> response = Map.of("data", Map.of("reactions", java.util.List.of(Map.of(
                "emoji", "👍",
                "user_id", "guest-1"))));
        when(messageClient.toggleReaction(MESSAGE_ID, request)).thenReturn(response);

        Map<String, Object> result = widgetPublicService.toggleReaction(CHANNEL_ID, access, MESSAGE_ID, "👍");

        assertThat(result).isSameAs(response);
    }

    @Test
    void toggleReactionRejectsMessagesOutsideTheVisibleConversation() {
        stubWidgetConversation();
        var access = new WidgetOrderIdentity.Access("guest-1", "", "", 0);
        when(messageClient.getMessageById(MESSAGE_ID)).thenReturn(
                Map.of("conversation_id", "conv-2"), Map.of("conversation_id", "conv-1", "is_internal", true));
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> widgetPublicService.toggleReaction(CHANNEL_ID, access, MESSAGE_ID, "👍"))
                    .isInstanceOfSatisfying(org.springframework.web.server.ResponseStatusException.class,
                            e -> assertThat(e.getStatusCode()).isEqualTo(org.springframework.http.HttpStatus.NOT_FOUND));
        }
        verify(messageClient, never()).toggleReaction(any(), any());
    }

    @Test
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

    private void stubActiveWidget() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(channelOfType(ChannelType.WEB_WIDGET)));
        when(tenantStatusGuard.isTenantActive("tenant-1")).thenReturn(true);
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-1");
        when(conversationClient.getOrCreateActiveConversation(any(), any(), any(), any())).thenReturn("conv-1");
    }

    private iuh.fit.channelservice.dto.request.SaveMessageRequest savedMessage() {
        ArgumentCaptor<iuh.fit.channelservice.dto.request.SaveMessageRequest> captor =
                ArgumentCaptor.forClass(iuh.fit.channelservice.dto.request.SaveMessageRequest.class);
        verify(messageClient).saveMessage(captor.capture());
        return captor.getValue();
    }

    @Test
    void visitorFilesComeOnlyFromUploadTokensOncePrivateAttachmentsAreOn() {
        stubActiveWidget();
        var access = new WidgetOrderIdentity.Access("guest-1", "", "", 0);
        var stored = Map.<String, Object>of("id", "a1", "storage_key", "chat/attachments/v2/tenant-1/x_photo.png");
        when(attachmentService.privateAttachmentsEnabled()).thenReturn(true);
        when(attachmentService.attachmentsFromTokens(any(), org.mockito.ArgumentMatchers.eq("guest-1"),
                org.mockito.ArgumentMatchers.eq(java.util.List.of("token-1")))).thenReturn(java.util.List.of(stored));

        widgetPublicService.processWidgetMessage(WidgetMessageRequest.builder()
                .channelId(CHANNEL_ID).guestId("guest-1").content("")
                .attachmentTokens(java.util.List.of("token-1"))
                .attachments(java.util.List.of(Map.of("storage_key", "telegram/other/c/m/forged.jpg",
                        "file_url", "https://evil.example/x")))
                .build(), access);

        var saved = savedMessage();
        assertThat(saved.getAttachments()).containsExactly(stored);
        assertThat(saved.getMessageType()).isEqualTo("MEDIA");
    }

    @Test
    void uploadTokensNeedAVisitorSession() {
        stubActiveWidget();
        assertThatThrownBy(() -> widgetPublicService.processWidgetMessage(WidgetMessageRequest.builder()
                .channelId(CHANNEL_ID).guestId("guest-1").attachmentTokens(java.util.List.of("token-1")).build()))
                .isInstanceOf(IllegalArgumentException.class);
        verify(messageClient, never()).saveMessage(any());
    }

    @Test
    void legacyBrowserNamedFilesStillWorkWhilePrivateAttachmentsAreOff() {
        stubActiveWidget();
        when(attachmentService.privateAttachmentsEnabled()).thenReturn(false);
        var legacy = Map.<String, Object>of("file_url", "https://bucket.s3.amazonaws.com/widget/a.png");

        widgetPublicService.processWidgetMessage(WidgetMessageRequest.builder()
                .channelId(CHANNEL_ID).guestId("guest-1").messageType("MEDIA")
                .attachments(java.util.List.of(legacy)).build());

        assertThat(savedMessage().getAttachments()).containsExactly(legacy);
    }

}
