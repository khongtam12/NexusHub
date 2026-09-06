package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.TelegramApiClient;
import iuh.fit.channelservice.dto.request.CreateGuestContactRequest;
import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.dto.telegram.TelegramChat;
import iuh.fit.channelservice.dto.telegram.TelegramMessage;
import iuh.fit.channelservice.dto.telegram.TelegramUpdate;
import iuh.fit.channelservice.dto.telegram.TelegramUser;
import iuh.fit.channelservice.dto.telegram.TelegramWebhookInfo;
import iuh.fit.channelservice.exception.InvalidWebhookSecretException;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TelegramServiceTest {

    private static final String CHANNEL_ID = "channel-1";
    private static final String TENANT_ID = "tenant-1";
    private static final String BOT_TOKEN = "123456:AAEtestTokenValue";
    private static final String SECRET = "s3cr3t";

    @Mock
    private TenantChannelRepository tenantChannelRepository;
    @Mock
    private TelegramApiClient telegramApiClient;
    @Mock
    private ContactClient contactClient;
    @Mock
    private ConversationClient conversationClient;
    @Mock
    private MessageClient messageClient;

    @InjectMocks
    private TelegramService telegramService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(telegramService, "webhookPublicBaseUrl", "https://nexus.example.com");
    }

    private TenantChannel telegramChannel(boolean active) {
        Map<String, Object> config = new HashMap<>();
        config.put(TelegramService.CONFIG_BOT_TOKEN, BOT_TOKEN);
        config.put(TelegramService.CONFIG_WEBHOOK_SECRET, SECRET);
        return TenantChannel.builder()
                .id(CHANNEL_ID)
                .tenantId(TENANT_ID)
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot hỗ trợ")
                .config(config)
                .isActive(active)
                .build();
    }

    private TelegramUpdate updateWithText(String text) {
        return TelegramUpdate.builder()
                .updateId(1L)
                .message(TelegramMessage.builder()
                        .messageId(10L)
                        .from(TelegramUser.builder().id(555L).firstName("Lan").lastName("Nguyễn").build())
                        .chat(TelegramChat.builder().id(555L).type("private").build())
                        .text(text)
                        .build())
                .build();
    }

    @Test
    void handleUpdate_luuTinNhanVaoDungContactVaConversation() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-9");
        when(conversationClient.getOrCreateActiveConversation(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("conv-9");
        when(messageClient.saveMessage(any())).thenReturn(Map.of("id", "msg-9"));

        String messageId = telegramService.handleUpdate(CHANNEL_ID, updateWithText("chào shop"), SECRET);

        assertThat(messageId).isEqualTo("msg-9");

        ArgumentCaptor<CreateGuestContactRequest> contactCaptor = ArgumentCaptor
                .forClass(CreateGuestContactRequest.class);
        verify(contactClient).getOrCreateGuestContact(contactCaptor.capture());
        assertThat(contactCaptor.getValue().getGuestId()).isEqualTo("555");
        assertThat(contactCaptor.getValue().getChannelType()).isEqualTo("TELEGRAM");
        assertThat(contactCaptor.getValue().getName()).isEqualTo("Lan Nguyễn");
        assertThat(contactCaptor.getValue().getTenantId()).isEqualTo(TENANT_ID);

        verify(conversationClient).getOrCreateActiveConversation("contact-9", "TELEGRAM", TENANT_ID, CHANNEL_ID);

        ArgumentCaptor<SaveMessageRequest> msgCaptor = ArgumentCaptor.forClass(SaveMessageRequest.class);
        verify(messageClient).saveMessage(msgCaptor.capture());
        SaveMessageRequest saved = msgCaptor.getValue();
        assertThat(saved.getConversationId()).isEqualTo("conv-9");
        assertThat(saved.getContent()).isEqualTo("chào shop");
        assertThat(saved.getSenderType()).isEqualTo("CUSTOMER");
        assertThat(saved.getDirection()).isEqualTo("INBOUND");
    }

    @Test
    void handleUpdate_tinNhanKhongCoTextThiLuuPlaceholderChuKhongBoQua() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-9");
        when(conversationClient.getOrCreateActiveConversation(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("conv-9");
        when(messageClient.saveMessage(any())).thenReturn(Map.of("id", "msg-9"));

        telegramService.handleUpdate(CHANNEL_ID, updateWithText(null), SECRET);

        ArgumentCaptor<SaveMessageRequest> msgCaptor = ArgumentCaptor.forClass(SaveMessageRequest.class);
        verify(messageClient).saveMessage(msgCaptor.capture());
        assertThat(msgCaptor.getValue().getContent()).isEqualTo("[Loại tin nhắn chưa hỗ trợ]");
    }

    @Test
    void handleUpdate_secretTokenSaiThiTuChoi() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));

        assertThatThrownBy(() -> telegramService.handleUpdate(CHANNEL_ID, updateWithText("hello"), "sai-secret"))
                .isInstanceOf(InvalidWebhookSecretException.class)
                .hasMessageContaining("Secret token");

        verify(messageClient, never()).saveMessage(any());
    }

    /**
     * Webhook luôn trả 200 nên Telegram không ghi nhận gì khi pipeline gãy. Lỗi phải
     * được lưu lại ở kênh, nếu không tin nhắn của khách mất không dấu vết.
     */
    @Test
    void recordInboundFailure_luuLyDoVaThoiDiemVaoConfig() {
        TenantChannel channel = telegramChannel(true);
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(channel));

        telegramService.recordInboundFailure(CHANNEL_ID, "contact-service không truy cập được");

        ArgumentCaptor<TenantChannel> captor = ArgumentCaptor.forClass(TenantChannel.class);
        verify(tenantChannelRepository).save(captor.capture());
        Map<String, Object> config = captor.getValue().getConfig();
        assertThat(config.get(TelegramService.CONFIG_LAST_INBOUND_ERROR))
                .isEqualTo("contact-service không truy cập được");
        assertThat(config.get(TelegramService.CONFIG_LAST_INBOUND_ERROR_AT)).isNotNull();
    }

    @Test
    void handleUpdate_thanhCongThiXoaDauVetLoiCu() {
        TenantChannel channel = telegramChannel(true);
        channel.getConfig().put(TelegramService.CONFIG_LAST_INBOUND_ERROR, "contact-service chết");
        channel.getConfig().put(TelegramService.CONFIG_LAST_INBOUND_ERROR_AT, 1_700_000_000L);
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(channel));
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-9");
        when(conversationClient.getOrCreateActiveConversation(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("conv-9");
        when(messageClient.saveMessage(any())).thenReturn(Map.of("id", "msg-9"));

        telegramService.handleUpdate(CHANNEL_ID, updateWithText("chào shop"), SECRET);

        ArgumentCaptor<TenantChannel> captor = ArgumentCaptor.forClass(TenantChannel.class);
        verify(tenantChannelRepository).save(captor.capture());
        assertThat(captor.getValue().getConfig())
                .doesNotContainKeys(TelegramService.CONFIG_LAST_INBOUND_ERROR,
                        TelegramService.CONFIG_LAST_INBOUND_ERROR_AT);
    }

    /** Không có gì để xoá thì đừng ghi DB mỗi tin nhắn. */
    @Test
    void handleUpdate_khongCoLoiCuThiKhongGhiLaiKenh() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-9");
        when(conversationClient.getOrCreateActiveConversation(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("conv-9");
        when(messageClient.saveMessage(any())).thenReturn(Map.of("id", "msg-9"));

        telegramService.handleUpdate(CHANNEL_ID, updateWithText("chào shop"), SECRET);

        verify(tenantChannelRepository, never()).save(any());
    }

    @Test
    void handleUpdate_kenhDangTatThiKhongLuuTinNhan() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(false)));

        assertThatThrownBy(() -> telegramService.handleUpdate(CHANNEL_ID, updateWithText("hello"), SECRET))
                .isInstanceOf(IllegalStateException.class);

        verify(messageClient, never()).saveMessage(any());
    }

    @Test
    void handleUpdate_kenhKhongPhaiTelegramThiTuChoi() {
        TenantChannel widget = TenantChannel.builder()
                .id(CHANNEL_ID)
                .tenantId(TENANT_ID)
                .channelType(ChannelType.WEB_WIDGET)
                .isActive(true)
                .build();
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(widget));

        assertThatThrownBy(() -> telegramService.handleUpdate(CHANNEL_ID, updateWithText("hello"), SECRET))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("không phải kênh Telegram");
    }

    @Test
    void handleUpdate_updateKhongKemMessageThiBoQua() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));

        String result = telegramService.handleUpdate(CHANNEL_ID, TelegramUpdate.builder().updateId(2L).build(), SECRET);

        assertThat(result).isNull();
        verify(messageClient, never()).saveMessage(any());
    }

    @Test
    void registerWebhook_luuBotUsernameVaSinhSecretKhiChuaCo() {
        Map<String, Object> config = new HashMap<>();
        config.put(TelegramService.CONFIG_BOT_TOKEN, BOT_TOKEN);
        TenantChannel channel = TenantChannel.builder()
                .id(CHANNEL_ID)
                .tenantId(TENANT_ID)
                .channelType(ChannelType.TELEGRAM)
                .config(config)
                .isActive(true)
                .build();
        when(telegramApiClient.getMe(BOT_TOKEN))
                .thenReturn(TelegramUser.builder().id(1L).username("nexus_support_bot").build());

        telegramService.registerWebhook(channel);

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> secretCaptor = ArgumentCaptor.forClass(String.class);
        verify(telegramApiClient).setWebhook(eq(BOT_TOKEN), urlCaptor.capture(), secretCaptor.capture());

        assertThat(urlCaptor.getValue())
                .isEqualTo("https://nexus.example.com/api/v1/public/telegram/webhook/" + CHANNEL_ID);
        assertThat(secretCaptor.getValue()).isNotBlank();
        assertThat(channel.getConfig()).containsEntry(TelegramService.CONFIG_BOT_USERNAME, "nexus_support_bot");
        assertThat(channel.getConfig().get(TelegramService.CONFIG_WEBHOOK_SECRET))
                .isEqualTo(secretCaptor.getValue());
    }

    @Test
    void registerWebhook_tokenSaiThiNemLoiVaKhongDangKyWebhook() {
        Map<String, Object> config = new HashMap<>();
        config.put(TelegramService.CONFIG_BOT_TOKEN, BOT_TOKEN);
        TenantChannel channel = TenantChannel.builder()
                .id(CHANNEL_ID)
                .tenantId(TENANT_ID)
                .channelType(ChannelType.TELEGRAM)
                .config(config)
                .isActive(true)
                .build();
        when(telegramApiClient.getMe(BOT_TOKEN))
                .thenThrow(new TelegramApiException("Telegram từ chối yêu cầu getMe: Unauthorized", 401));

        assertThatThrownBy(() -> telegramService.registerWebhook(channel))
                .isInstanceOf(TelegramApiException.class)
                .hasMessageContaining("Unauthorized");

        verify(telegramApiClient, never()).setWebhook(anyString(), anyString(), anyString());
    }

    @Test
    void registerWebhook_chuaCauHinhPublicUrlThiBaoLoiRoRang() {
        ReflectionTestUtils.setField(telegramService, "webhookPublicBaseUrl", "");
        Map<String, Object> config = new HashMap<>();
        config.put(TelegramService.CONFIG_BOT_TOKEN, BOT_TOKEN);
        TenantChannel channel = TenantChannel.builder()
                .id(CHANNEL_ID)
                .channelType(ChannelType.TELEGRAM)
                .config(config)
                .build();

        assertThatThrownBy(() -> telegramService.registerWebhook(channel))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TELEGRAM_WEBHOOK_PUBLIC_URL");
    }

    @Test
    void describeConnection_webhookTroDungChoThiBaoDangKetNoi() {
        TenantChannel channel = telegramChannel(true);
        channel.getConfig().put(TelegramService.CONFIG_BOT_USERNAME, "nexus_support_bot");
        when(telegramApiClient.getWebhookInfo(BOT_TOKEN)).thenReturn(TelegramWebhookInfo.builder()
                .url("https://nexus.example.com/api/v1/public/telegram/webhook/" + CHANNEL_ID)
                .pendingUpdateCount(0)
                .build());

        TelegramConnectionResponse status = telegramService.describeConnection(channel);

        assertThat(status.isConnected()).isTrue();
        assertThat(status.getBotUsername()).isEqualTo("nexus_support_bot");
    }

    /** Ca hay gặp nhất ở máy dev: tunnel đổi địa chỉ, webhook cũ trỏ vào URL đã chết. */
    @Test
    void describeConnection_webhookTroSangUrlKhacThiBaoChuaKetNoi() {
        TenantChannel channel = telegramChannel(true);
        when(telegramApiClient.getWebhookInfo(BOT_TOKEN)).thenReturn(TelegramWebhookInfo.builder()
                .url("https://cu-roi.ngrok-free.app/api/v1/public/telegram/webhook/" + CHANNEL_ID)
                .lastErrorMessage("Connection timed out")
                .build());

        TelegramConnectionResponse status = telegramService.describeConnection(channel);

        assertThat(status.isConnected()).isFalse();
        assertThat(status.getLastErrorMessage()).isEqualTo("Connection timed out");
        assertThat(status.getMessage()).contains("trỏ sang địa chỉ khác");
    }

    @Test
    void describeConnection_botChuaGanWebhookNao() {
        TenantChannel channel = telegramChannel(true);
        when(telegramApiClient.getWebhookInfo(BOT_TOKEN))
                .thenReturn(TelegramWebhookInfo.builder().url("").build());

        TelegramConnectionResponse status = telegramService.describeConnection(channel);

        assertThat(status.isConnected()).isFalse();
        assertThat(status.getMessage()).contains("chưa gắn webhook");
    }

    /**
     * Telegram không xoá last_error_message khi gọi lại thành công, và setWebhook đè
     * lên cùng URL cũng không reset. Phải gỡ trước rồi mới đăng ký lại thì nút "Kết
     * nối lại" mới thật sự dọn được lỗi cũ.
     */
    @Test
    void registerWebhook_goWebhookCuTruocKhiDangKyLai() {
        TenantChannel channel = telegramChannel(true);
        channel.getConfig().put(TelegramService.CONFIG_LAST_INBOUND_ERROR, "contact-service chết");
        when(telegramApiClient.getMe(BOT_TOKEN))
                .thenReturn(TelegramUser.builder().id(1L).username("nexus_support_bot").build());

        telegramService.registerWebhook(channel);

        InOrder inOrder = inOrder(telegramApiClient);
        inOrder.verify(telegramApiClient).deleteWebhook(BOT_TOKEN);
        inOrder.verify(telegramApiClient).setWebhook(eq(BOT_TOKEN), anyString(), eq(SECRET));

        assertThat(channel.getConfig().get(TelegramService.CONFIG_WEBHOOK_REGISTERED_AT)).isNotNull();
        assertThat(channel.getConfig()).doesNotContainKey(TelegramService.CONFIG_LAST_INBOUND_ERROR);
    }

    /** Gỡ webhook cũ hỏng thì vẫn phải đăng ký tiếp, không được chặn cả thao tác. */
    @Test
    void registerWebhook_goWebhookCuThatBaiVanDangKyTiep() {
        TenantChannel channel = telegramChannel(true);
        when(telegramApiClient.getMe(BOT_TOKEN))
                .thenReturn(TelegramUser.builder().id(1L).username("nexus_support_bot").build());
        doThrow(new TelegramApiException("Telegram từ chối yêu cầu deleteWebhook: Too Many Requests", 429))
                .when(telegramApiClient).deleteWebhook(BOT_TOKEN);

        telegramService.registerWebhook(channel);

        verify(telegramApiClient).setWebhook(eq(BOT_TOKEN), anyString(), eq(SECRET));
    }

    /** Lỗi có trước lần đăng ký gần nhất là tàn dư của sự cố đã xong, không phải tình trạng hiện tại. */
    @Test
    void describeConnection_loiTelegramCuHonLanDangKyThiDanhDauLaCu() {
        TenantChannel channel = telegramChannel(true);
        channel.getConfig().put(TelegramService.CONFIG_WEBHOOK_REGISTERED_AT, 2_000L);
        when(telegramApiClient.getWebhookInfo(BOT_TOKEN)).thenReturn(TelegramWebhookInfo.builder()
                .url("https://nexus.example.com/api/v1/public/telegram/webhook/" + CHANNEL_ID)
                .lastErrorDate(1_000L)
                .lastErrorMessage("Wrong response from the webhook: 530")
                .build());

        TelegramConnectionResponse status = telegramService.describeConnection(channel);

        assertThat(status.isConnected()).isTrue();
        assertThat(status.isLastErrorStale()).isTrue();
        assertThat(status.getMessage()).isEqualTo("Webhook đang hoạt động.");
    }

    @Test
    void describeConnection_loiTelegramSauLanDangKyThiVanConHieuLuc() {
        TenantChannel channel = telegramChannel(true);
        channel.getConfig().put(TelegramService.CONFIG_WEBHOOK_REGISTERED_AT, 1_000L);
        when(telegramApiClient.getWebhookInfo(BOT_TOKEN)).thenReturn(TelegramWebhookInfo.builder()
                .url("https://nexus.example.com/api/v1/public/telegram/webhook/" + CHANNEL_ID)
                .lastErrorDate(5_000L)
                .lastErrorMessage("Wrong response from the webhook: 530")
                .build());

        TelegramConnectionResponse status = telegramService.describeConnection(channel);

        assertThat(status.isLastErrorStale()).isFalse();
        assertThat(status.getLastErrorDate()).isEqualTo(5_000L);
    }

    /** Webhook trỏ đúng chỗ nhưng pipeline gãy: không được báo xanh như bình thường. */
    @Test
    void describeConnection_pipelineGayThiNoiRoTinChuaVaoInbox() {
        TenantChannel channel = telegramChannel(true);
        channel.getConfig().put(TelegramService.CONFIG_LAST_INBOUND_ERROR, "contact-service không truy cập được");
        channel.getConfig().put(TelegramService.CONFIG_LAST_INBOUND_ERROR_AT, 1_700_000_000L);
        when(telegramApiClient.getWebhookInfo(BOT_TOKEN)).thenReturn(TelegramWebhookInfo.builder()
                .url("https://nexus.example.com/api/v1/public/telegram/webhook/" + CHANNEL_ID)
                .build());

        TelegramConnectionResponse status = telegramService.describeConnection(channel);

        assertThat(status.isConnected()).isTrue();
        assertThat(status.getLastInboundErrorMessage()).isEqualTo("contact-service không truy cập được");
        assertThat(status.getLastInboundErrorAt()).isEqualTo(1_700_000_000L);
        assertThat(status.getMessage()).contains("chưa vào Inbox");
    }

    @Test
    void reconnect_dangKyLaiWebhookDuDoiToken() {
        TenantChannel channel = telegramChannel(true);
        when(telegramApiClient.getMe(BOT_TOKEN))
                .thenReturn(TelegramUser.builder().id(1L).username("nexus_support_bot").build());
        when(telegramApiClient.getWebhookInfo(BOT_TOKEN)).thenReturn(TelegramWebhookInfo.builder()
                .url("https://nexus.example.com/api/v1/public/telegram/webhook/" + CHANNEL_ID)
                .build());

        TelegramConnectionResponse status = telegramService.reconnect(channel);

        verify(telegramApiClient).setWebhook(eq(BOT_TOKEN),
                eq("https://nexus.example.com/api/v1/public/telegram/webhook/" + CHANNEL_ID), eq(SECRET));
        assertThat(status.isConnected()).isTrue();
    }

    /**
     * Kênh tạm dừng đã bị unregisterWebhook lúc tắt (xem ChannelService). Đăng ký lại
     * ở đây sẽ phá vỡ đúng ý nghĩa "tạm dừng": Telegram gọi webhook trở lại trong khi
     * handleUpdate() vẫn từ chối vì isActive=false, tin nhắn khách vẫn mất nhưng kèm
     * báo lỗi hệ thống gây hiểu nhầm thay vì Telegram tự biết không có webhook.
     */
    @Test
    void reconnect_kenhDangTamDungThiTuChoiKhongDangKyWebhook() {
        TenantChannel channel = telegramChannel(false);

        assertThatThrownBy(() -> telegramService.reconnect(channel))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("tạm dừng");

        verify(telegramApiClient, never()).setWebhook(anyString(), anyString(), anyString());
        verify(telegramApiClient, never()).getMe(anyString());
    }

    @Test
    void isConfigured_phanBietKenhDaCoTokenHayChua() {
        assertThat(telegramService.isConfigured(telegramChannel(true))).isTrue();

        TenantChannel chuaCoToken = TenantChannel.builder()
                .id(CHANNEL_ID)
                .channelType(ChannelType.TELEGRAM)
                .config(new HashMap<>())
                .build();
        assertThat(telegramService.isConfigured(chuaCoToken)).isFalse();
    }

    @Test
    void sendOutboundText_dungTokenCuaChinhKenhDo() {
        TenantChannel channel = telegramChannel(true);

        telegramService.sendOutboundText(channel, "555", "Chào bạn");

        verify(telegramApiClient).sendMessage(BOT_TOKEN, "555", "Chào bạn");
    }
}
