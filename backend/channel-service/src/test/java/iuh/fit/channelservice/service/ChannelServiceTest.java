package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.request.CreateChannelRequest;
import iuh.fit.channelservice.dto.request.UpdateChannelRequest;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.exception.ChannelNotFoundException;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.mapper.ChannelMapper;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.model.TelegramWebhookCleanupTask;
import iuh.fit.channelservice.repository.TelegramWebhookCleanupTaskRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.util.SecretCipher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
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
    private static final String TENANT_KHAC = "tenant-2";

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
    @Mock
    private TelegramWebhookCleanupTaskRepository cleanupTaskRepository;

    @Spy
    private SecretCipher secretCipher = cipherThat();

    private static SecretCipher cipherThat() {
        SecretCipher cipher = new SecretCipher(
                java.util.Base64.getEncoder().encodeToString("test-only-key-32-bytes-!!-123456".getBytes()));
        cipher.initKey();
        return cipher;
    }

    @InjectMocks
    private ChannelService channelService;

    private String vanTay(String botToken) {
        return secretCipher.fingerprint(botToken);
    }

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

        channelService.createChannel(request, TENANT_ID);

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

        assertThatThrownBy(() -> channelService.createChannel(request, TENANT_ID))
                .isInstanceOf(RuntimeException.class);

        verify(tenantChannelRepository).deleteById("channel-moi");
    }

    @Test
    void taoKenh_telegramTuChoiToken_thiNemNguyenLoiGocSauKhiBoiHoan() {
        CreateChannelRequest request = CreateChannelRequest.builder()
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot hỏng")
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "sai-token"))
                .build();
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> {
            TenantChannel saved = invocation.getArgument(0);
            saved.setId("channel-moi");
            return saved;
        });
        TelegramApiException loiGoc = new TelegramApiException("Telegram từ chối yêu cầu getMe: Unauthorized", 401);
        org.mockito.Mockito.doThrow(loiGoc).when(telegramService).registerWebhook(any(TenantChannel.class));

        assertThatThrownBy(() -> channelService.createChannel(request, TENANT_ID)).isSameAs(loiGoc);

        verify(tenantChannelRepository).deleteById("channel-moi");
    }

    @Test
    void deleteChannel_goWebhookTruocKhiXoaKenhTelegram() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));

        channelService.deleteChannel("telegram-1", TENANT_ID);

        verify(telegramService).unregisterWebhook(telegram);
        assertThat(telegram.getDeletedAt()).isNotNull();
        assertThat(telegram.isActive()).isFalse();
        verify(tenantChannelRepository).save(telegram);
        verify(tenantChannelRepository, never()).delete(any());
    }

    @Test
    void xoaKenh_goWebhookHong_thiGhiLaiViecConNoKemToken() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(telegramService.unregisterWebhook(telegram)).thenReturn(false);
        when(telegramService.botTokenOf(telegram)).thenReturn("123456:AAEtoken");

        channelService.deleteChannel("telegram-1", TENANT_ID);

        org.mockito.ArgumentCaptor<TelegramWebhookCleanupTask> captor =
                org.mockito.ArgumentCaptor.forClass(TelegramWebhookCleanupTask.class);
        verify(cleanupTaskRepository).save(captor.capture());
        assertThat(captor.getValue().getBotToken()).isEqualTo("123456:AAEtoken");
        assertThat(captor.getValue().getPreviousChannelId()).isEqualTo("telegram-1");
        assertThat(captor.getValue().isResolved()).isFalse();
        assertThat(telegram.getDeletedAt()).isNotNull();
        verify(tenantChannelRepository).save(telegram);
    }

    @Test
    void xoaKenh_goWebhookThanhCong_thiKhongGhiViecConNo() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(telegramService.unregisterWebhook(telegram)).thenReturn(true);

        channelService.deleteChannel("telegram-1", TENANT_ID);

        verify(cleanupTaskRepository, never()).save(any());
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
                .build(), TENANT_ID);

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

        channelService.toggleChannelStatus("telegram-1", TENANT_ID);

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

        channelService.toggleChannelStatus("telegram-1", TENANT_ID);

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

        channelService.toggleChannelStatus("telegram-1", TENANT_ID);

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

        channelService.toggleChannelStatus("widget-1", TENANT_ID);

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
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(telegramService.reconnect(telegram)).thenReturn(
                TelegramConnectionResponse.builder().channelId("telegram-1").connected(true).build());

        TelegramConnectionResponse status = channelService.reconnectTelegram("telegram-1", TENANT_ID);

        assertThat(status.isConnected()).isTrue();
        verify(telegramService).reconnect(telegram);
        // botUsername/webhookSecret do reconnect ghi vào config phải được lưu lại.
        verify(tenantChannelRepository).save(telegram);
    }

    @Test
    void taoKenh_dungLaiTokenCuaKenhKhacThiTuChoi() {
        TenantChannel dangDung = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findFirstByBotTokenFingerprint(vanTay("123456:AAEtoken")))
                .thenReturn(Optional.of(dangDung));

        CreateChannelRequest request = CreateChannelRequest.builder()
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot thứ hai")
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEtoken"))
                .build();

        assertThatThrownBy(() -> channelService.createChannel(request, TENANT_ID))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("đã được kết nối ở một kênh khác");

        verify(tenantChannelRepository, never()).save(any());
        verify(telegramService, never()).registerWebhook(any());
    }

    @Test
    void taoKenh_trungTokenVoiTenantKhac_chanNhungKhongLoTenantNao() {
        TenantChannel cuaTenantKhac = TenantChannel.builder()
                .id("telegram-cua-nguoi-khac")
                .tenantId(TENANT_KHAC)
                .channelType(ChannelType.TELEGRAM)
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEtoken"))
                .isActive(true)
                .build();
        when(tenantChannelRepository.findFirstByBotTokenFingerprint(vanTay("123456:AAEtoken")))
                .thenReturn(Optional.of(cuaTenantKhac));

        CreateChannelRequest request = CreateChannelRequest.builder()
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot đi mượn")
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEtoken"))
                .build();

        assertThatThrownBy(() -> channelService.createChannel(request, TENANT_ID))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining(TENANT_KHAC)
                .hasMessageNotContaining("telegram-cua-nguoi-khac");
    }

    @Test
    void doiSangTokenDaDungOKenhKhac_thiTuChoi() {
        TenantChannel dangSua = channel("telegram-1", ChannelType.TELEGRAM);
        TenantChannel kenhKhac = TenantChannel.builder()
                .id("telegram-2")
                .tenantId(TENANT_ID)
                .channelType(ChannelType.TELEGRAM)
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "999999:AAEtokenmoi"))
                .isActive(true)
                .build();
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(dangSua));
        when(tenantChannelRepository.findFirstByBotTokenFingerprint(vanTay("999999:AAEtokenmoi")))
                .thenReturn(Optional.of(kenhKhac));

        assertThatThrownBy(() -> channelService.updateChannel("telegram-1", UpdateChannelRequest.builder()
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "999999:AAEtokenmoi"))
                .build(), TENANT_ID))
                .isInstanceOf(IllegalArgumentException.class);

        verify(telegramService, never()).registerWebhook(any());
    }

    @Test
    void giuNguyenTokenCuaChinhKenhDo_khongBiCoiLaTrung() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.findFirstByBotTokenFingerprint(vanTay("123456:AAEtoken")))
                .thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        channelService.updateChannel("telegram-1", UpdateChannelRequest.builder()
                .displayName("Đổi mỗi tên")
                .build(), TENANT_ID);

        assertThat(telegram.getDisplayName()).isEqualTo("Đổi mỗi tên");
    }

    @Test
    void updateChannel_khongChoClientGhiDeWebhookSecret() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        telegram.getConfig().put(TelegramService.CONFIG_WEBHOOK_SECRET, "secret-that");
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        channelService.updateChannel("telegram-1", UpdateChannelRequest.builder()
                .config(Map.of(TelegramService.CONFIG_WEBHOOK_SECRET, "****hat"))
                .build(), TENANT_ID);

        assertThat(telegram.getConfig().get(TelegramService.CONFIG_WEBHOOK_SECRET)).isEqualTo("secret-that");
    }

    @Test
    void updateChannel_khongChoClientTuDatWebhookSecret() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        telegram.getConfig().put(TelegramService.CONFIG_WEBHOOK_SECRET, "secret-that");
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        channelService.updateChannel("telegram-1", UpdateChannelRequest.builder()
                .config(Map.of(TelegramService.CONFIG_WEBHOOK_SECRET, "secret-do-ke-tan-cong-chon"))
                .build(), TENANT_ID);

        assertThat(telegram.getConfig().get(TelegramService.CONFIG_WEBHOOK_SECRET)).isEqualTo("secret-that");
    }

    @Test
    void updateChannel_khongChoClientGhiDeDauVetLoiVaBotUsername() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        telegram.getConfig().put(TelegramService.CONFIG_BOT_USERNAME, "bot_that");
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Map<String, Object> gianLan = new HashMap<>();
        gianLan.put(TelegramService.CONFIG_BOT_USERNAME, "bot_gia_mao");
        gianLan.put(TelegramService.CONFIG_LAST_INBOUND_ERROR, "che giấu lỗi");
        gianLan.put(TelegramService.CONFIG_WEBHOOK_REGISTERED_AT, 999);

        channelService.updateChannel("telegram-1",
                UpdateChannelRequest.builder().config(gianLan).build(), TENANT_ID);

        assertThat(telegram.getConfig().get(TelegramService.CONFIG_BOT_USERNAME)).isEqualTo("bot_that");
        assertThat(telegram.getConfig()).doesNotContainKeys(
                TelegramService.CONFIG_LAST_INBOUND_ERROR, TelegramService.CONFIG_WEBHOOK_REGISTERED_AT);
    }

    @Test
    void updateChannel_vanChoGhiCacTruongCauHinhBinhThuong() {
        TenantChannel widget = channel("widget-1", ChannelType.WEB_WIDGET);
        when(tenantChannelRepository.findById("widget-1")).thenReturn(Optional.of(widget));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Map<String, Object> capNhat = new HashMap<>();
        capNhat.put("title", "Xin chào");
        capNhat.put("primaryColor", "#ff0000");
        capNhat.put("welcomeMessage", "Bạn cần giúp gì?");

        channelService.updateChannel("widget-1",
                UpdateChannelRequest.builder().config(capNhat).build(), TENANT_ID);

        assertThat(widget.getConfig()).containsEntry("title", "Xin chào")
                .containsEntry("primaryColor", "#ff0000")
                .containsEntry("welcomeMessage", "Bạn cần giúp gì?");
    }

    @Test
    void sagaHongSauKhiDaDangKyWebhook_thiGoWebhookTruocKhiXoaKenh() {
        CreateChannelRequest request = CreateChannelRequest.builder()
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot")
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEtoken"))
                .build();
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> {
            TenantChannel saved = invocation.getArgument(0);
            saved.setId("channel-moi");
            return saved;
        });
        when(channelMapper.toChannelResponse(any(TenantChannel.class)))
                .thenThrow(new RuntimeException("hỏng sau khi đã đăng ký webhook"));

        assertThatThrownBy(() -> channelService.createChannel(request, TENANT_ID))
                .isInstanceOf(RuntimeException.class);

        verify(telegramService).unregisterWebhook(any(TenantChannel.class));
        verify(tenantChannelRepository).deleteById("channel-moi");
    }

    @Test
    void sagaHongTruocKhiDangKyWebhook_thiKhongGoiGoWebhook() {
        CreateChannelRequest request = CreateChannelRequest.builder()
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot")
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "sai-token"))
                .build();
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> {
            TenantChannel saved = invocation.getArgument(0);
            saved.setId("channel-moi");
            return saved;
        });
        org.mockito.Mockito.doThrow(new TelegramApiException("Unauthorized", 401))
                .when(telegramService).registerWebhook(any(TenantChannel.class));

        assertThatThrownBy(() -> channelService.createChannel(request, TENANT_ID))
                .isInstanceOf(RuntimeException.class);

        verify(telegramService, never()).unregisterWebhook(any());
        verify(tenantChannelRepository).deleteById("channel-moi");
    }

    @Test
    void goWebhookHongVanXoaKenh() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(telegramService.unregisterWebhook(telegram)).thenReturn(false);

        channelService.deleteChannel("telegram-1", TENANT_ID);

        assertThat(telegram.getDeletedAt()).isNotNull();
        assertThat(telegram.isActive()).isFalse();
        verify(tenantChannelRepository).save(telegram);
    }

    @Test
    void docKenhCuaTenantKhac_baoKhongTimThay() {
        when(tenantChannelRepository.findById("telegram-1"))
                .thenReturn(Optional.of(channel("telegram-1", ChannelType.TELEGRAM)));

        assertThatThrownBy(() -> channelService.getChannelByIdForTenant("telegram-1", TENANT_KHAC))
                .isInstanceOf(ChannelNotFoundException.class);
    }

    @Test
    void tatKenhCuaTenantKhac_biChanVaKhongDungToiWebhook() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));

        assertThatThrownBy(() -> channelService.toggleChannelStatus("telegram-1", TENANT_KHAC))
                .isInstanceOf(ChannelNotFoundException.class);

        assertThat(telegram.isActive()).isTrue();
        verify(telegramService, never()).unregisterWebhook(any());
        verify(tenantChannelRepository, never()).save(any());
    }

    @Test
    void xoaKenhCuaTenantKhac_biChanVaKhongGoWebhook() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));

        assertThatThrownBy(() -> channelService.deleteChannel("telegram-1", TENANT_KHAC))
                .isInstanceOf(ChannelNotFoundException.class);

        verify(telegramService, never()).unregisterWebhook(any());
        assertThat(telegram.getDeletedAt()).isNull();
        verify(tenantChannelRepository, never()).save(any());
    }

    @Test
    void suaKenhCuaTenantKhac_biChan() {
        when(tenantChannelRepository.findById("telegram-1"))
                .thenReturn(Optional.of(channel("telegram-1", ChannelType.TELEGRAM)));

        assertThatThrownBy(() -> channelService.updateChannel("telegram-1",
                UpdateChannelRequest.builder().displayName("bị chiếm").build(), TENANT_KHAC))
                .isInstanceOf(ChannelNotFoundException.class);

        verify(tenantChannelRepository, never()).save(any());
    }

    @Test
    void ketNoiLaiWebhookCuaTenantKhac_biChan() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));

        assertThatThrownBy(() -> channelService.reconnectTelegram("telegram-1", TENANT_KHAC))
                .isInstanceOf(ChannelNotFoundException.class);

        verify(telegramService, never()).reconnect(any());
    }

    @Test
    void xemTrangThaiKenhCuaTenantKhac_biChan() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));

        assertThatThrownBy(() -> channelService.getTelegramConnection("telegram-1", TENANT_KHAC))
                .isInstanceOf(ChannelNotFoundException.class);

        verify(telegramService, never()).describeConnection(any());
    }

    @Test
    void taoKenh_layTenantTheoHeaderChuKhongTheoBody() {
        CreateChannelRequest request = CreateChannelRequest.builder()
                .tenantId("tenant-client-tu-dat")
                .channelType(ChannelType.WEB_WIDGET)
                .displayName("Widget")
                .build();
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        channelService.createChannel(request, TENANT_ID);

        org.mockito.ArgumentCaptor<TenantChannel> captor =
                org.mockito.ArgumentCaptor.forClass(TenantChannel.class);
        verify(tenantChannelRepository).save(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT_ID);
    }

    @Test
    void lietKeKenh_theoTenantDaXacThucChuKhongTheoThamSo() {
        when(tenantChannelRepository.findByTenantIdAndDeletedAtIsNull(TENANT_ID)).thenReturn(List.of());

        channelService.getChannelsByTennant(TENANT_ID);

        verify(tenantChannelRepository).findByTenantIdAndDeletedAtIsNull(TENANT_ID);
        verify(tenantChannelRepository, never()).findByTenantIdAndDeletedAtIsNull(TENANT_KHAC);
    }

    /**
     * Xoá kênh chỉ đánh dấu deleted_at rồi chờ purge sau 30 ngày. Nếu liệt kê không
     * lọc thì kênh Telegram vừa xoá vẫn hiện trong trang cài đặt suốt thời gian đó.
     */
    @Test
    void lietKeKenh_khongTraVeKenhDaXoaMem() {
        channelService.getChannelsByTennant(TENANT_ID);

        verify(tenantChannelRepository).findByTenantIdAndDeletedAtIsNull(TENANT_ID);
        verify(tenantChannelRepository, never()).findByTenantId(any());
    }

    @Test
    void thieuHeaderTenant_thiTuChoiChuKhongLietKeTatCa() {
        assertThatThrownBy(() -> channelService.getChannelsByTennant(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> channelService.getChannelsByTennant("   "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void updateChannel_doiTokenThiDangKyLaiWebhook() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        channelService.updateChannel("telegram-1", UpdateChannelRequest.builder()
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "999999:AAEtokenmoi"))
                .build(), TENANT_ID);

        verify(telegramService).registerWebhook(telegram);
    }

    @Test
    void putTatKenh_thiGoWebhook() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(telegramService.isConfigured(telegram)).thenReturn(true);

        channelService.updateChannel("telegram-1", UpdateChannelRequest.builder().isActive(false).build(), TENANT_ID);

        assertThat(telegram.isActive()).isFalse();
        verify(telegramService).unregisterWebhook(telegram);
        verify(telegramService, never()).registerWebhook(any());
    }

    @Test
    void putBatLaiKenh_thiDangKyWebhook() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        telegram.setActive(false);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(telegramService.isConfigured(telegram)).thenReturn(true);

        channelService.updateChannel("telegram-1", UpdateChannelRequest.builder().isActive(true).build(), TENANT_ID);

        verify(telegramService).registerWebhook(telegram);
        verify(telegramService, never()).unregisterWebhook(any());
    }

    @Test
    void putKhongDoiTrangThai_thiKhongDungToiWebhook() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(telegramService.isConfigured(telegram)).thenReturn(true);

        channelService.updateChannel("telegram-1", UpdateChannelRequest.builder().isActive(true).build(), TENANT_ID);

        verify(telegramService, never()).registerWebhook(any());
        verify(telegramService, never()).unregisterWebhook(any());
    }

    @Test
    void doiBotKhiKenhDangTat_thiKhongDangKyBotMoiNhungVanGoBotCu() {
        TenantChannel telegram = kenhDangChayBotCu();
        telegram.setActive(false);
        when(telegramService.unregisterWebhookByToken("123456:AAEtoken", "telegram-1")).thenReturn(true);

        channelService.updateChannel("telegram-1", doiSangBotMoi(), TENANT_ID);

        verify(telegramService, never()).registerWebhook(any());
        verify(telegramService).unregisterWebhookByToken("123456:AAEtoken", "telegram-1");
    }

    private TenantChannel kenhDangChayBotCu() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        telegram.getConfig().put(TelegramService.CONFIG_WEBHOOK_SECRET, "secret-cu");
        telegram.getConfig().put(TelegramService.CONFIG_BOT_USERNAME, "bot_cu");
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        return telegram;
    }

    private UpdateChannelRequest doiSangBotMoi() {
        return UpdateChannelRequest.builder()
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "999999:AAEtokenmoi"))
                .build();
    }

    @Test
    void doiBot_goWebhookBotCuSauKhiLuu() {
        TenantChannel telegram = kenhDangChayBotCu();
        when(telegramService.unregisterWebhookByToken("123456:AAEtoken", "telegram-1")).thenReturn(true);

        channelService.updateChannel("telegram-1", doiSangBotMoi(), TENANT_ID);

        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(telegramService, tenantChannelRepository);
        inOrder.verify(telegramService).registerWebhook(telegram);
        inOrder.verify(tenantChannelRepository).save(telegram);
        inOrder.verify(telegramService).unregisterWebhookByToken("123456:AAEtoken", "telegram-1");
        verify(cleanupTaskRepository, never()).save(any());
    }

    @Test
    void doiBot_thiBoSecretCuDeDangKySecretMoi() {
        kenhDangChayBotCu();
        java.util.concurrent.atomic.AtomicReference<Object> secretLucDangKy =
                new java.util.concurrent.atomic.AtomicReference<>("chưa gọi");
        org.mockito.Mockito.doAnswer(invocation -> {
            TenantChannel arg = invocation.getArgument(0);
            secretLucDangKy.set(arg.getConfig().get(TelegramService.CONFIG_WEBHOOK_SECRET));
            return null;
        }).when(telegramService).registerWebhook(any(TenantChannel.class));

        channelService.updateChannel("telegram-1", doiSangBotMoi(), TENANT_ID);

        assertThat(secretLucDangKy.get()).isNull();
    }

    @Test
    void doiBot_goBotCuHong_thiGhiViecConNoKemTokenCu() {
        kenhDangChayBotCu();
        when(telegramService.unregisterWebhookByToken("123456:AAEtoken", "telegram-1")).thenReturn(false);

        channelService.updateChannel("telegram-1", doiSangBotMoi(), TENANT_ID);

        org.mockito.ArgumentCaptor<TelegramWebhookCleanupTask> captor =
                org.mockito.ArgumentCaptor.forClass(TelegramWebhookCleanupTask.class);
        verify(cleanupTaskRepository).save(captor.capture());
        assertThat(captor.getValue().getBotToken()).isEqualTo("123456:AAEtoken");
        assertThat(captor.getValue().getBotUsername()).isEqualTo("bot_cu");
        assertThat(captor.getValue().getPreviousChannelId()).isEqualTo("telegram-1");
    }

    @Test
    void doiBot_tokenMoiSai_thiKhongLuuVaKhongGoBotCu() {
        kenhDangChayBotCu();
        org.mockito.Mockito.doThrow(new TelegramApiException("Unauthorized", 401))
                .when(telegramService).registerWebhook(any(TenantChannel.class));

        assertThatThrownBy(() -> channelService.updateChannel("telegram-1", doiSangBotMoi(), TENANT_ID))
                .isInstanceOf(TelegramApiException.class);

        verify(tenantChannelRepository, never()).save(any());
        verify(telegramService, never()).unregisterWebhookByToken(any(), any());
    }

    @Test
    void doiBot_luuHong_thiGoWebhookBotMoiVaGiuBotCu() {
        TenantChannel telegram = kenhDangChayBotCu();
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenThrow(
                new org.springframework.orm.ObjectOptimisticLockingFailureException(TenantChannel.class, "telegram-1"));

        assertThatThrownBy(() -> channelService.updateChannel("telegram-1", doiSangBotMoi(), TENANT_ID))
                .isInstanceOf(org.springframework.orm.ObjectOptimisticLockingFailureException.class);

        verify(telegramService).unregisterWebhook(telegram);
        verify(telegramService, never()).unregisterWebhookByToken(any(), any());
    }
}
