package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.request.CreateChannelRequest;
import iuh.fit.channelservice.dto.request.FacebookOAuthConnectRequest;
import iuh.fit.channelservice.dto.request.UpdateChannelRequest;
import iuh.fit.channelservice.dto.facebook.FacebookOAuthPendingSelection;
import iuh.fit.channelservice.dto.facebook.FacebookPageAccount;
import iuh.fit.channelservice.dto.facebook.OAuthState;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.exception.ChannelNotFoundException;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.lifecycle.ChannelLifecycleHandlers;
import iuh.fit.channelservice.lifecycle.EmailChannelHandler;
import iuh.fit.channelservice.lifecycle.TelegramChannelHandler;
import iuh.fit.channelservice.mapper.ChannelMapper;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.model.ChannelCleanupTask;
import iuh.fit.channelservice.policy.ChannelConfigPolicies;
import iuh.fit.channelservice.policy.TelegramConfigPolicy;
import iuh.fit.channelservice.repository.ChannelCleanupTaskRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.util.SecretCipher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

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
    private FacebookService facebookService;
    @Mock
    private PlanEntitlementGuard planEntitlementGuard;
    @Mock
    private TenantChannelSettingService channelSettingService;
    @Mock
    private ChannelCleanupTaskRepository cleanupTaskRepository;

    @Spy
    private SecretCipher secretCipher = cipherThat();

    private static SecretCipher cipherThat() {
        SecretCipher cipher = new SecretCipher(
                java.util.Base64.getEncoder().encodeToString("test-only-key-32-bytes-!!-123456".getBytes()));
        cipher.initKey();
        return cipher;
    }

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private InstagramService instagramService;

    private final ChannelConfigPolicies configPolicies = new ChannelConfigPolicies(List.of(new TelegramConfigPolicy()));

    private ChannelService channelService;

    /**
     * Handler thật dựng trên các mock: các test dưới đây kiểm tra hành vi của cả luồng
     * (ChannelService + handler), không phải từng mảnh riêng.
     */
    @BeforeEach
    void setUp() {
        ChannelLifecycleHandlers handlers = new ChannelLifecycleHandlers(List.of(
                new TelegramChannelHandler(tenantChannelRepository, telegramService, secretCipher, cleanupTaskRepository),
                new EmailChannelHandler(tenantChannelRepository, rabbitTemplate)));
        channelService = new ChannelService(tenantChannelRepository, channelMapper, workspaceClient,
                conversationClient, telegramService, facebookService, instagramService, configPolicies, handlers,
                planEntitlementGuard, channelSettingService);
    }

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
    void reconnectFacebookSelectedPage_chiLamMoiCredentialsVaGiuNguyenChannel() {
        TenantChannel facebook = channel("facebook-1", ChannelType.FB_MESSENGER);
        facebook.setConfig(new HashMap<>(Map.of(
                FacebookService.CONFIG_PAGE_ID, "page-1",
                FacebookService.CONFIG_PAGE_ACCESS_TOKEN, "old-token",
                "targetInboxId", "inbox-1")));
        OAuthState state = new OAuthState();
        state.setTenantId(TENANT_ID);
        state.setChannelId("facebook-1");
        FacebookOAuthPendingSelection pending = FacebookOAuthPendingSelection.builder()
                .state(state)
                .pages(List.of(FacebookPageAccount.builder().id("page-1").name("My Page").accessToken("new-token").build()))
                .build();
        when(tenantChannelRepository.findById("facebook-1")).thenReturn(Optional.of(facebook));
        when(facebookService.consumeOAuthPageSelection("selection-1", "page-1")).thenReturn(pending);
        when(facebookService.serverAppSecret()).thenReturn("app-secret");
        when(tenantChannelRepository.save(facebook)).thenReturn(facebook);
        when(channelMapper.toChannelResponse(facebook)).thenReturn(ChannelResponse.builder().id("facebook-1").build());

        ChannelResponse result = channelService.reconnectFacebookSelectedPage("facebook-1",
                FacebookOAuthConnectRequest.builder().selectionToken("selection-1").pageId("page-1").build(), TENANT_ID);

        assertThat(result.getId()).isEqualTo("facebook-1");
        assertThat(facebook.getConfig())
                .containsEntry(FacebookService.CONFIG_PAGE_ID, "page-1")
                .containsEntry(FacebookService.CONFIG_PAGE_ACCESS_TOKEN, "new-token")
                .containsEntry(FacebookService.CONFIG_APP_SECRET, "app-secret")
                .containsEntry("targetInboxId", "inbox-1");
        verify(facebookService).registerPageSubscription(facebook);
        verify(tenantChannelRepository).save(facebook);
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

        verify(planEntitlementGuard).requireQuotaCapacity(TENANT_ID, "MAX_CHANNELS", 0L);
        verify(telegramService).registerWebhook(any(TenantChannel.class));
    }

    /**
     * registerWebhook giữ lại webhookSecret đang có trong config. Nếu lúc tạo kênh không
     * bỏ khoá hệ thống thì client tự chọn được secret, và ai biết secret đó cũng giả được
     * update gửi vào webhook của kênh.
     */
    @Test
    void createChannel_khongChoClientTuDatKeyHeThong() {
        Map<String, Object> config = new HashMap<>();
        config.put(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEtoken");
        config.put(TelegramService.CONFIG_WEBHOOK_SECRET, "secret-client-tu-dat");
        config.put(TelegramService.CONFIG_BOT_USERNAME, "bot_gia");
        config.put(TelegramService.CONFIG_LAST_INBOUND_ERROR, "lỗi giả");
        config.put("targetInboxId", "inbox-1");
        CreateChannelRequest request = CreateChannelRequest.builder()
                .tenantId(TENANT_ID)
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot hỗ trợ")
                .config(config)
                .build();
        java.util.concurrent.atomic.AtomicReference<Map<String, Object>> configLucDangKy =
                new java.util.concurrent.atomic.AtomicReference<>();
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        org.mockito.Mockito.doAnswer(invocation -> {
            TenantChannel arg = invocation.getArgument(0);
            configLucDangKy.set(new HashMap<>(arg.getConfig()));
            return null;
        }).when(telegramService).registerWebhook(any(TenantChannel.class));

        channelService.createChannel(request, TENANT_ID);

        assertThat(configLucDangKy.get())
                .doesNotContainKeys(TelegramService.CONFIG_WEBHOOK_SECRET, TelegramService.CONFIG_BOT_USERNAME,
                        TelegramService.CONFIG_LAST_INBOUND_ERROR)
                .containsEntry(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEtoken")
                .containsEntry("targetInboxId", "inbox-1");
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

        org.mockito.ArgumentCaptor<ChannelCleanupTask> captor =
                org.mockito.ArgumentCaptor.forClass(ChannelCleanupTask.class);
        verify(cleanupTaskRepository).save(captor.capture());
        assertThat(captor.getValue().getCredential()).isEqualTo("123456:AAEtoken");
        assertThat(captor.getValue().getChannelType()).isEqualTo(ChannelType.TELEGRAM);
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
        when(tenantChannelRepository.findFirstByIdentityFingerprint(ChannelType.TELEGRAM.name(), vanTay("123456:AAEtoken")))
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
        when(tenantChannelRepository.findFirstByIdentityFingerprint(ChannelType.TELEGRAM.name(), vanTay("123456:AAEtoken")))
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
        when(tenantChannelRepository.findFirstByIdentityFingerprint(ChannelType.TELEGRAM.name(), vanTay("999999:AAEtokenmoi")))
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
        when(tenantChannelRepository.findFirstByIdentityFingerprint(ChannelType.TELEGRAM.name(), vanTay("123456:AAEtoken")))
                .thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(any(TenantChannel.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        channelService.updateChannel("telegram-1", UpdateChannelRequest.builder()
                .displayName("Đổi mỗi tên")
                .build(), TENANT_ID);

        assertThat(telegram.getDisplayName()).isEqualTo("Đổi mỗi tên");
    }

    private String dauVanTayCua(TenantChannel channel) {
        Object value = channel.getConfig().get(ChannelConfigPolicies.IDENTITY_FINGERPRINT);
        return value != null ? String.valueOf(value) : null;
    }

    @Test
    void taoKenhTelegram_thiLuuDauVanTayCuaTokenVaoConfig() {
        CreateChannelRequest request = CreateChannelRequest.builder()
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot hỗ trợ")
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEtoken"))
                .build();
        java.util.List<String> dauVanTayMoiLanLuu = new java.util.ArrayList<>();
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> {
            TenantChannel saved = invocation.getArgument(0);
            dauVanTayMoiLanLuu.add(dauVanTayCua(saved));
            return saved;
        });

        channelService.createChannel(request, TENANT_ID);

        // Lưu lần đầu (trước khi đăng ký webhook) đã phải có, để unique index chặn được
        // hai request đua nhau; lần lưu sau khi đăng ký webhook cũng không được làm mất.
        assertThat(dauVanTayMoiLanLuu).containsExactly(vanTay("123456:AAEtoken"), vanTay("123456:AAEtoken"));
    }

    @Test
    void taoKenh_clientTuGuiDauVanTay_thiBiThayBangGiaTriTinhTuToken() {
        Map<String, Object> config = new HashMap<>();
        config.put(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEtoken");
        config.put(ChannelConfigPolicies.IDENTITY_FINGERPRINT, "van-tay-cua-bot-nguoi-khac");
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> invocation.getArgument(0));

        channelService.createChannel(CreateChannelRequest.builder()
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot hỗ trợ")
                .config(config)
                .build(), TENANT_ID);

        org.mockito.ArgumentCaptor<TenantChannel> captor = org.mockito.ArgumentCaptor.forClass(TenantChannel.class);
        verify(tenantChannelRepository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        assertThat(dauVanTayCua(captor.getValue())).isEqualTo(vanTay("123456:AAEtoken"));
    }

    @Test
    void taoKenhWidget_clientTuGuiDauVanTay_thiKhongLuu() {
        Map<String, Object> config = new HashMap<>();
        config.put(ChannelConfigPolicies.IDENTITY_FINGERPRINT, "van-tay-gia");
        config.put("domain", "https://shop.example.com");
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> invocation.getArgument(0));

        channelService.createChannel(CreateChannelRequest.builder()
                .channelType(ChannelType.WEB_WIDGET)
                .displayName("Widget")
                .config(config)
                .build(), TENANT_ID);

        org.mockito.ArgumentCaptor<TenantChannel> captor = org.mockito.ArgumentCaptor.forClass(TenantChannel.class);
        verify(tenantChannelRepository).save(captor.capture());
        assertThat(captor.getValue().getConfig()).doesNotContainKey(ChannelConfigPolicies.IDENTITY_FINGERPRINT);
    }

    @Test
    void doiToken_thiDauVanTayDoiTheo() {
        TenantChannel telegram = kenhDangChayBotCu();
        telegram.getConfig().put(ChannelConfigPolicies.IDENTITY_FINGERPRINT, vanTay("123456:AAEtoken"));

        channelService.updateChannel("telegram-1", doiSangBotMoi(), TENANT_ID);

        assertThat(dauVanTayCua(telegram)).isEqualTo(vanTay("999999:AAEtokenmoi"));
    }

    @Test
    void suaKenh_clientKhongGhiDeDuocDauVanTay() {
        TenantChannel telegram = kenhDangChayBotCu();
        telegram.getConfig().put(ChannelConfigPolicies.IDENTITY_FINGERPRINT, vanTay("123456:AAEtoken"));

        channelService.updateChannel("telegram-1", UpdateChannelRequest.builder()
                .config(Map.of(ChannelConfigPolicies.IDENTITY_FINGERPRINT, "van-tay-gia"))
                .build(), TENANT_ID);

        assertThat(dauVanTayCua(telegram)).isEqualTo(vanTay("123456:AAEtoken"));
    }

    @Test
    void xoaKenh_thiBoDauVanTayDeBotDungLaiDuocNgay() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        telegram.getConfig().put(ChannelConfigPolicies.IDENTITY_FINGERPRINT, vanTay("123456:AAEtoken"));
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(telegramService.unregisterWebhook(telegram)).thenReturn(true);

        channelService.deleteChannel("telegram-1", TENANT_ID);

        org.mockito.ArgumentCaptor<TenantChannel> captor = org.mockito.ArgumentCaptor.forClass(TenantChannel.class);
        verify(tenantChannelRepository).save(captor.capture());
        assertThat(captor.getValue().getConfig()).doesNotContainKey(ChannelConfigPolicies.IDENTITY_FINGERPRINT);
        // Token vẫn giữ lại cho job dọn webhook còn nợ.
        assertThat(captor.getValue().getConfig()).containsKey(TelegramService.CONFIG_BOT_TOKEN);
    }

    @Test
    void luuHongVi_uniqueIndexDanhTinh_thiBaoTrungBot() {
        TenantChannel telegram = kenhDangChayBotCu();
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenThrow(
                new org.springframework.dao.DataIntegrityViolationException("could not execute statement",
                        new RuntimeException("duplicate key value violates unique constraint \""
                                + ChannelService.IDENTITY_FINGERPRINT_INDEX + "\"")));

        assertThatThrownBy(() -> channelService.updateChannel("telegram-1", doiSangBotMoi(), TENANT_ID))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("đã được kết nối ở một kênh khác");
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
                .domain("https://shop.example.com")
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

        org.mockito.ArgumentCaptor<ChannelCleanupTask> captor =
                org.mockito.ArgumentCaptor.forClass(ChannelCleanupTask.class);
        verify(cleanupTaskRepository).save(captor.capture());
        assertThat(captor.getValue().getCredential()).isEqualTo("123456:AAEtoken");
        assertThat(captor.getValue().getChannelType()).isEqualTo(ChannelType.TELEGRAM);
        assertThat(captor.getValue().getLabel()).isEqualTo("bot_cu");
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

    // ------------------------------------------------ thứ tự saga và luồng email

    @Test
    void taoKenhTelegram_dungThuTuSaga() {
        CreateChannelRequest request = CreateChannelRequest.builder()
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot")
                .domain("shop.example.com")
                .targetInboxId("inbox-1")
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEtoken"))
                .build();
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> {
            TenantChannel saved = invocation.getArgument(0);
            saved.setId("channel-moi");
            return saved;
        });

        channelService.createChannel(request, TENANT_ID);

        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(
                tenantChannelRepository, workspaceClient, conversationClient, telegramService, channelMapper);
        inOrder.verify(tenantChannelRepository).findFirstByIdentityFingerprint(any(), any());
        inOrder.verify(tenantChannelRepository).save(any(TenantChannel.class));
        inOrder.verify(workspaceClient).registerVerifiedDomain(TENANT_ID, "shop.example.com");
        inOrder.verify(conversationClient).mapChannelToInbox(TENANT_ID, "inbox-1", "channel-moi");
        inOrder.verify(telegramService).registerWebhook(any(TenantChannel.class));
        inOrder.verify(tenantChannelRepository).save(any(TenantChannel.class));
        inOrder.verify(channelMapper).toChannelResponse(any(TenantChannel.class));
    }

    @Test
    void sagaHongSauKhiDangKyWebhook_goWebhookRoiMoiXoaKenh() {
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
        when(channelMapper.toChannelResponse(any(TenantChannel.class))).thenThrow(new RuntimeException("hỏng"));

        assertThatThrownBy(() -> channelService.createChannel(request, TENANT_ID)).hasMessage("hỏng");

        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(telegramService, tenantChannelRepository);
        inOrder.verify(telegramService).unregisterWebhook(any(TenantChannel.class));
        inOrder.verify(tenantChannelRepository).deleteById("channel-moi");
    }

    /** Lưu lại sau khi đăng ký webhook mà đụng unique index (đua) thì vẫn phải gỡ webhook vừa đăng ký. */
    @Test
    void luuLaiSauDangKyWebhookBiChanTrung_thiGoWebhookVaXoaKenh() {
        CreateChannelRequest request = CreateChannelRequest.builder()
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot")
                .config(Map.of(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEtoken"))
                .build();
        java.util.concurrent.atomic.AtomicInteger lanLuu = new java.util.concurrent.atomic.AtomicInteger();
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> {
            if (lanLuu.incrementAndGet() == 2) {
                throw new org.springframework.dao.DataIntegrityViolationException("dup",
                        new RuntimeException("violates unique constraint \"" + ChannelService.IDENTITY_FINGERPRINT_INDEX + "\""));
            }
            TenantChannel saved = invocation.getArgument(0);
            saved.setId("channel-moi");
            return saved;
        });

        assertThatThrownBy(() -> channelService.createChannel(request, TENANT_ID))
                .hasMessageContaining("đã được kết nối ở một kênh khác");

        verify(telegramService).unregisterWebhook(any(TenantChannel.class));
        verify(tenantChannelRepository).deleteById("channel-moi");
    }

    @Test
    void taoKenhWidget_khongGoiRaNgoaiNgoaiDomainVaInbox() {
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> invocation.getArgument(0));

        channelService.createChannel(CreateChannelRequest.builder()
                .channelType(ChannelType.WEB_WIDGET)
                .displayName("Widget")
                .config(Map.of("color", "#fff", "domain", "https://shop.example.com"))
                .build(), TENANT_ID);

        verify(tenantChannelRepository).save(any(TenantChannel.class));
        org.mockito.Mockito.verifyNoInteractions(telegramService, rabbitTemplate, cleanupTaskRepository);
    }

    private Map<String, Object> emailConfig() {
        Map<String, Object> config = new HashMap<>();
        config.put("email", " Support@Shop.com ");
        config.put("mailProvider", "IMAP");
        config.put("targetInboxId", "inbox-1");
        config.put("connectionStatus", "CONNECTED");
        config.put("imapHost", "imap.shop.com");
        config.put("imapPort", 993);
        config.put("imapFolder", "INBOX");
        return config;
    }

    private TenantChannel emailChannel(boolean active) {
        Map<String, Object> config = emailConfig();
        config.put("email", "support@shop.com");
        config.put("mailboxEmail", "support@shop.com");
        config.put("replyTo", "support@shop.com");
        TenantChannel channel = TenantChannel.builder()
                .id("email-1")
                .tenantId(TENANT_ID)
                .channelType(ChannelType.EMAIL)
                .displayName("Hỗ trợ")
                .config(config)
                .isActive(active)
                .build();
        when(tenantChannelRepository.findById("email-1")).thenReturn(Optional.of(channel));
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> invocation.getArgument(0));
        return channel;
    }

    private iuh.fit.channelservice.dto.event.EmailChannelLifecycleEvent capturedEmailEvent(String routingKey) {
        org.mockito.ArgumentCaptor<Object> captor = org.mockito.ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate).convertAndSend(org.mockito.ArgumentMatchers.eq(
                iuh.fit.channelservice.config.EmailChannelLifecycleRabbitConfig.EXCHANGE),
                org.mockito.ArgumentMatchers.eq(routingKey), captor.capture());
        return (iuh.fit.channelservice.dto.event.EmailChannelLifecycleEvent) captor.getValue();
    }

    @Test
    void taoKenhEmail_chuanHoaConfigVaBaoNotificationService() {
        when(tenantChannelRepository.save(any(TenantChannel.class))).thenAnswer(invocation -> {
            TenantChannel saved = invocation.getArgument(0);
            saved.setId("email-moi");
            return saved;
        });

        channelService.createChannel(CreateChannelRequest.builder()
                .channelType(ChannelType.EMAIL)
                .displayName("Hỗ trợ")
                .config(emailConfig())
                .build(), TENANT_ID);

        org.mockito.ArgumentCaptor<TenantChannel> saved = org.mockito.ArgumentCaptor.forClass(TenantChannel.class);
        verify(tenantChannelRepository).save(saved.capture());
        assertThat(saved.getValue().getConfig())
                .containsEntry("email", "support@shop.com")
                .containsEntry("mailboxEmail", "support@shop.com")
                .containsEntry("replyTo", "support@shop.com")
                .doesNotContainKey(ChannelConfigPolicies.IDENTITY_FINGERPRINT);
        verify(tenantChannelRepository).existsEmailChannelByMailboxEmail("support@shop.com", null);

        var event = capturedEmailEvent(
                iuh.fit.channelservice.config.EmailChannelLifecycleRabbitConfig.CREATED_ROUTING_KEY);
        assertThat(event.getEventType()).isEqualTo("EMAIL_CHANNEL_CREATED");
        assertThat(event.getChannelId()).isEqualTo("email-moi");
        assertThat(event.getMailboxEmail()).isEqualTo("support@shop.com");
        assertThat(event.getProvider()).isEqualTo("IMAP");
        verifyNoTelegram();
    }

    @Test
    void taoKenhEmail_mailboxDaDung_thiKhongLuu() {
        when(tenantChannelRepository.existsEmailChannelByMailboxEmail("support@shop.com", null)).thenReturn(true);

        assertThatThrownBy(() -> channelService.createChannel(CreateChannelRequest.builder()
                .channelType(ChannelType.EMAIL)
                .displayName("Hỗ trợ")
                .config(emailConfig())
                .build(), TENANT_ID))
                .isInstanceOf(iuh.fit.channelservice.exception.EmailChannelConflictException.class);

        verify(tenantChannelRepository, never()).save(any());
        org.mockito.Mockito.verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void batKenhEmail_mailboxDangChayOKenhKhac_thiChanTruocKhiLuu() {
        emailChannel(false);
        when(tenantChannelRepository.existsActiveEmailChannelByMailboxEmail("support@shop.com", "email-1"))
                .thenReturn(true);

        assertThatThrownBy(() -> channelService.toggleChannelStatus("email-1", TENANT_ID))
                .isInstanceOf(iuh.fit.channelservice.exception.EmailChannelConflictException.class);

        verify(tenantChannelRepository, never()).save(any());
        org.mockito.Mockito.verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void tatKenhEmail_thiBaoDoiTrangThai() {
        emailChannel(true);

        channelService.toggleChannelStatus("email-1", TENANT_ID);

        var event = capturedEmailEvent(
                iuh.fit.channelservice.config.EmailChannelLifecycleRabbitConfig.STATUS_CHANGED_ROUTING_KEY);
        assertThat(event.getEventType()).isEqualTo("EMAIL_CHANNEL_STATUS_CHANGED");
        assertThat(event.getActive()).isFalse();
        verify(tenantChannelRepository, never()).existsActiveEmailChannelByMailboxEmail(any(), any());
        verifyNoTelegram();
    }

    @Test
    void suaKenhEmail_doiTrangThai_thiBaoSauKhiLuu() {
        emailChannel(true);

        channelService.updateChannel("email-1", UpdateChannelRequest.builder().isActive(false).build(), TENANT_ID);

        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(tenantChannelRepository, rabbitTemplate);
        inOrder.verify(tenantChannelRepository).save(any(TenantChannel.class));
        inOrder.verify(rabbitTemplate).convertAndSend(any(String.class), any(String.class), any(Object.class));
        assertThat(capturedEmailEvent(
                iuh.fit.channelservice.config.EmailChannelLifecycleRabbitConfig.STATUS_CHANGED_ROUTING_KEY).getActive())
                .isFalse();
    }

    @Test
    void suaKenhEmail_khongDoiTrangThai_thiKhongBao() {
        emailChannel(true);

        channelService.updateChannel("email-1", UpdateChannelRequest.builder().displayName("Tên mới").build(), TENANT_ID);

        org.mockito.Mockito.verifyNoInteractions(rabbitTemplate);
        verify(tenantChannelRepository).existsActiveEmailChannelByMailboxEmail("support@shop.com", "email-1");
    }

    @Test
    void xoaKenhEmail_thiBaoDoiTrangThaiVaKhongDungToiTelegram() {
        emailChannel(true);

        channelService.deleteChannel("email-1", TENANT_ID);

        assertThat(capturedEmailEvent(
                iuh.fit.channelservice.config.EmailChannelLifecycleRabbitConfig.STATUS_CHANGED_ROUTING_KEY).getActive())
                .isFalse();
        verifyNoTelegram();
    }

    private void verifyNoTelegram() {
        org.mockito.Mockito.verifyNoInteractions(telegramService, cleanupTaskRepository);
    }

    @Test
    void haiHandlerChoCungMotKenh_thiTuChoiKhoiDong() {
        assertThatThrownBy(() -> new ChannelLifecycleHandlers(List.of(
                new EmailChannelHandler(tenantChannelRepository, rabbitTemplate),
                new EmailChannelHandler(tenantChannelRepository, rabbitTemplate))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void assignBrand_chiDoiBrandKhongDungToiConfigCuaKenh() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        Map<String, Object> config = new HashMap<>(Map.of("botToken", "secret"));
        telegram.setConfig(config);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(telegram)).thenReturn(telegram);

        channelService.assignBrand("telegram-1", "brand-1", TENANT_ID);

        assertThat(telegram.getBrandId()).isEqualTo("brand-1");
        assertThat(telegram.getConfig()).isEqualTo(Map.of("botToken", "secret"));
        verify(tenantChannelRepository).save(telegram);
    }

    @Test
    void assignBrand_giaTriRongNghiaLaVeBrandMacDinh() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        telegram.setBrandId("brand-1");
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));
        when(tenantChannelRepository.save(telegram)).thenReturn(telegram);

        channelService.assignBrand("telegram-1", " ", TENANT_ID);

        assertThat(telegram.getBrandId()).isNull();
    }

    @Test
    void assignBrand_chanKenhCuaTenantKhac() {
        TenantChannel telegram = channel("telegram-1", ChannelType.TELEGRAM);
        when(tenantChannelRepository.findById("telegram-1")).thenReturn(Optional.of(telegram));

        assertThatThrownBy(() -> channelService.assignBrand("telegram-1", "brand-1", "tenant-khac"))
                .isInstanceOf(ChannelNotFoundException.class);
        verify(tenantChannelRepository, never()).save(telegram);
    }

    @Test
    void updateChannel_khongChoKichHoatWidgetKhiChuaKhaiBaoDomain() {
        TenantChannel widget = channel("widget-1", ChannelType.WEB_WIDGET);
        when(tenantChannelRepository.findById("widget-1")).thenReturn(Optional.of(widget));
        UpdateChannelRequest request = new UpdateChannelRequest();
        request.setIsActive(true);

        assertThatThrownBy(() -> channelService.updateChannel("widget-1", request, TENANT_ID))
                .isInstanceOf(IllegalArgumentException.class);
        verify(tenantChannelRepository, never()).save(widget);
    }

    @Test
    void updateChannel_khongChoXoaHetDomainKhiDangBatGioiHan() {
        TenantChannel widget = channel("widget-1", ChannelType.WEB_WIDGET);
        widget.getConfig().put("enforceDomain", true);
        widget.getConfig().put("domain", "shop.example.com");
        when(tenantChannelRepository.findById("widget-1")).thenReturn(Optional.of(widget));
        UpdateChannelRequest request = new UpdateChannelRequest();
        request.setDomain("");

        assertThatThrownBy(() -> channelService.updateChannel("widget-1", request, TENANT_ID))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private TenantChannel emailChannel(Map<String, Object> config) {
        Map<String, Object> merged = new HashMap<>(config);
        merged.put("mailboxEmail", "support@acme.test");
        return TenantChannel.builder()
                .id("email-1")
                .tenantId(TENANT_ID)
                .channelType(ChannelType.EMAIL)
                .displayName("Support")
                .config(merged)
                .isActive(true)
                .build();
    }

    @Test
    void verifyEmailChannel_workspaceSettingsOverrideChannelConfig() {
        when(tenantChannelRepository.findAll()).thenReturn(List.of(emailChannel(Map.of(
                "convertToTickets", false,
                "defaultTicketType", "old-type"))));
        when(channelSettingService.emailInboundSettings(TENANT_ID)).thenReturn(Map.of(
                "convertToTickets", true,
                "defaultTicketType", "new-type",
                "replyClosedConversationPolicy", "CREATE_NEW"));

        EmailChannelVerificationResponse response = channelService.verifyEmailChannel("support@acme.test");

        assertThat(response.getValid()).isTrue();
        assertThat(response.getConfig())
                .containsEntry("convertToTickets", true)
                .containsEntry("defaultTicketType", "new-type")
                .containsEntry("replyClosedConversationPolicy", "CREATE_NEW");
    }

    @Test
    void verifyEmailChannel_keepsChannelConfigWhenWorkspaceHasNoValue() {
        when(tenantChannelRepository.findAll()).thenReturn(List.of(emailChannel(Map.of(
                "convertToTickets", true,
                "defaultTicketType", "legacy-type"))));
        when(channelSettingService.emailInboundSettings(TENANT_ID)).thenReturn(Map.of());

        EmailChannelVerificationResponse response = channelService.verifyEmailChannel("support@acme.test");

        assertThat(response.getConfig())
                .containsEntry("convertToTickets", true)
                .containsEntry("defaultTicketType", "legacy-type")
                .doesNotContainKey("replyClosedConversationPolicy");
    }
}
