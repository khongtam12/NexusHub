package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.StorageClient;
import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.request.WidgetMessageRequest;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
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

/**
 * Endpoint widget là public, không cần đăng nhập. Trước đây nó chỉ tra channel
 * theo id mà không kiểm tra loại kênh, nên ai biết id của một kênh Telegram cũng
 * bơm được tin nhắn giả mạo "từ Telegram" vào inbox của tenant đó.
 */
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
    private WorkspaceClient workspaceClient;
    @Mock
    private StorageClient storageClient;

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
}
