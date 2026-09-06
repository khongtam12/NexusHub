package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.request.CreateChannelRequest;
import iuh.fit.channelservice.dto.request.UpdateChannelRequest;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.mapper.ChannelMapper;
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
import java.util.List;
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
class ChannelServiceTest {

    private static final String TENANT_ID = "tenant-1";

    @Mock
    private TenantChannelRepository tenantChannelRepository;
    @Mock
    private ChannelMapper channelMapper;
    @Mock
    private WorkspaceClient workspaceClient;
    @Mock
    private ConversationClient conversationClient;
    @Mock
    private TelegramService telegramService;

    @InjectMocks
    private ChannelService channelService;

    private TenantChannel channel(String id, ChannelType type) {
        Map<String, Object> config = new HashMap<>();
        if (type == ChannelType.TELEGRAM) {
            config.put(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEtoken");
        }
        return TenantChannel.builder()
                .id(id)
                .tenantId(TENANT_ID)
                .channelType(type)
                .displayName(type.name())
                .config(config)
                .isActive(true)
                .build();
    }

    /**
     * Nhánh tra theo appId phục vụ widget nhúng public. Trước đây nó lấy kênh đầu
     * tiên bất kỳ của tenant, nên tenant có bot Telegram sẽ bị trả về kênh Telegram
     * kèm token qua endpoint không cần đăng nhập.
     */
    @Test
    void getChannelById_traVeWidgetChuKhongPhaiKenhTelegramCuaCungTenant() {
        when(tenantChannelRepository.findById("app-id-cua-tenant")).thenReturn(Optional.empty());
        when(workspaceClient.getTenantIdByAppId("app-id-cua-tenant")).thenReturn(TENANT_ID);

        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        TenantChannel widget = channel("widget-1", ChannelType.WEB_WIDGET);
        // Telegram đứng trước trong danh sách để bảo đảm không phải "may mà đúng".
        when(tenantChannelRepository.findByTenantId(TENANT_ID)).thenReturn(List.of(telegram, widget));
        when(channelMapper.toChannelResponse(widget))
                .thenReturn(ChannelResponse.builder().id("widget-1").channelType(ChannelType.WEB_WIDGET).build());

        ChannelResponse response = channelService.getChannelById("app-id-cua-tenant");

        assertThat(response.getId()).isEqualTo("widget-1");
        verify(channelMapper, never()).toChannelResponse(telegram);
    }

    @Test
    void getChannelById_tenantChiCoKenhTelegramThiBaoKhongTimThay() {
        when(tenantChannelRepository.findById("app-id-cua-tenant")).thenReturn(Optional.empty());
        when(workspaceClient.getTenantIdByAppId("app-id-cua-tenant")).thenReturn(TENANT_ID);
        when(tenantChannelRepository.findByTenantId(TENANT_ID))
                .thenReturn(List.of(channel("telegram-1", ChannelType.TELEGRAM)));

        assertThatThrownBy(() -> channelService.getChannelById("app-id-cua-tenant"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void createChannel_kenhTelegramThiDangKyWebhook() {
        CreateChannelRequest request = CreateChannelRequest.builder()
                .tenantId(TENANT_ID)
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot hỗ trợ")
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEtoken"))
                .build();
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        channelService.createChannel(request);

        verify(telegramService).registerWebhook(any(TenantChannel.class));
    }

    /**
     * Token sai thì đăng ký webhook hỏng; kênh vừa tạo phải được xoá đi, nếu không
     * người dùng còn lại một kênh chết không bao giờ nhận được tin nhắn.
     */
    @Test
    void createChannel_dangKyWebhookThatBaiThiXoaKenhVuaTao() {
        CreateChannelRequest request = CreateChannelRequest.builder()
                .tenantId(TENANT_ID)
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot hỏng")
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "sai-token"))
                .build();
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> {
            TenantChannel saved = invocation.getArgument(0);
            saved.setId("channel-moi");
            return saved;
        });
        org.mockito.Mockito.doThrow(new TelegramApiException("Unauthorized", 401))
                .when(telegramService).registerWebhook(any(TenantChannel.class));

        assertThatThrownBy(() -> channelService.createChannel(request))
                .isInstanceOf(RuntimeException.class);

        verify(tenantChannelRepository).deleteById("channel-moi");
    }

    @Test
    void deleteChannel_goWebhookTruocKhiXoaKenhTelegram() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));

        channelService.deleteChannel("telegram-1");

        verify(telegramService).unregisterWebhook(telegram);
        verify(tenantChannelRepository).delete(telegram);
    }

    /**
     * Mapper trả token đã mask; nếu client gửi ngược chuỗi đó lên thì không được
     * ghi đè token thật bằng dấu sao.
     */
    @Test
    void updateChannel_boQuaBotTokenDaMaskDeKhongGhiDeTokenThat() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        channelService.updateChannel("telegram-1", UpdateChannelRequest.builder()
                .displayName("Tên mới")
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "****oken"))
                .build());

        assertThat(telegram.getConfig().get(TelegramService.CONFIG_BOT_TOKEN)).isEqualTo("123456:AAEtoken");
        verify(telegramService, never()).registerWebhook(any());
    }

    /**
     * Tắt kênh mà để nguyên webhook thì Telegram vẫn gửi tin về rồi bị từ chối:
     * tin nhắn của khách mất lặng lẽ và log đầy lỗi.
     */
    @Test
    void toggleTat_thiGoWebhook() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        telegram.setActive(true);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(telegramService.isConfigured(telegram)).thenReturn(true);

        channelService.toggleChannelStatus("telegram-1");

        assertThat(telegram.isActive()).isFalse();
        verify(telegramService).unregisterWebhook(telegram);
        verify(telegramService, never()).registerWebhook(any());
    }

    @Test
    void toggleBat_thiDangKyLaiWebhook() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        telegram.setActive(false);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(telegramService.isConfigured(telegram)).thenReturn(true);

        channelService.toggleChannelStatus("telegram-1");

        assertThat(telegram.isActive()).isTrue();
        verify(telegramService).registerWebhook(telegram);
        verify(telegramService, never()).unregisterWebhook(any());
    }

    /** Kênh Telegram chưa kịp cấu hình token thì bật/tắt vẫn phải chạy, không ném lỗi. */
    @Test
    void toggleKenhTelegramChuaCoToken_khongGoiBotApi() {
        TenantChannel telegram = TenantChannel.builder()
                .id("telegram-1")
                .tenantId(TENANT_ID)
                .channelType(ChannelType.TELEGRAM)
                .config(new HashMap<>())
                .isActive(false)
                .build();
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(telegramService.isConfigured(telegram)).thenReturn(false);

        channelService.toggleChannelStatus("telegram-1");

        assertThat(telegram.isActive()).isTrue();
        verify(telegramService, never()).registerWebhook(any());
        verify(telegramService, never()).unregisterWebhook(any());
    }

    @Test
    void toggleKenhWidget_khongDungToiTelegram() {
        TenantChannel widget = channel("widget-1", ChannelType.WEB_WIDGET);
        when(tenantChannelRepository.findById("widget-1")).thenReturn(Optional.of(widget));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        channelService.toggleChannelStatus("widget-1");

        verify(telegramService, never()).registerWebhook(any());
        verify(telegramService, never()).unregisterWebhook(any());
    }

    /**
     * URL webhook phụ thuộc biến môi trường; tunnel dev đổi địa chỉ sau mỗi lần
     * restart. Không có đường đăng ký lại khi token không đổi thì kênh kẹt luôn.
     */
    @Test
    void reconnectTelegram_dangKyLaiVaLuuConfigMoi() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(telegramService.requireTelegramChannel("telegram-1")).thenReturn(telegram);
        when(telegramService.reconnect(telegram)).thenReturn(
                TelegramConnectionResponse.builder().channelId("telegram-1").connected(true).build());

        TelegramConnectionResponse status = channelService.reconnectTelegram("telegram-1");

        assertThat(status.isConnected()).isTrue();
        verify(telegramService).reconnect(telegram);
        // botUsername/webhookSecret do reconnect ghi vào config phải được lưu lại.
        verify(tenantChannelRepository).save(telegram);
    }

    @Test
    void updateChannel_doiTokenThiDangKyLaiWebhook() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        channelService.updateChannel("telegram-1", UpdateChannelRequest.builder()
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "999999:AAEtokenmoi"))
                .build());

        verify(telegramService).registerWebhook(telegram);
    }
}
