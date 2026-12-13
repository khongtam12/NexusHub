package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.TelegramApiClient;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.dto.request.CreateGuestContactRequest;
import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.dto.telegram.TelegramChat;
import iuh.fit.channelservice.dto.telegram.TelegramMessage;
import iuh.fit.channelservice.dto.telegram.TelegramMessageReactionUpdated;
import iuh.fit.channelservice.dto.telegram.TelegramReactionType;
import iuh.fit.channelservice.dto.telegram.TelegramUpdate;
import iuh.fit.channelservice.dto.telegram.TelegramUser;
import iuh.fit.channelservice.dto.telegram.TelegramWebhookInfo;
import iuh.fit.channelservice.exception.InvalidWebhookSecretException;
import iuh.fit.channelservice.exception.MediaTransferException;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.inbound.ChatInboundPipeline;
import iuh.fit.channelservice.inbound.TelegramInboundAdapter;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelConversationBindingRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
    @Mock
    private InboundMessageOutboxService inboundMessageOutboxService;
    @Mock
    private InboundOutboxFeatureFlags inboundOutboxFeatureFlags;
    @Mock
    private ChannelDeliveryTracker deliveryTracker;
    @Mock
    private ChannelConversationBindingRepository bindingRepository;
    @Mock
    private TenantStatusGuard tenantStatusGuard;
    @Mock
    private ChannelMediaStorage mediaStorage;

    private TelegramService telegramService;

    @BeforeEach
    void setUp() {
        // Run the real URL-or-key choice; it delegates legacy URLs to the stubbed fetchForUpload.
        org.mockito.Mockito.lenient().when(mediaStorage.fetchAttachment(any(), any())).thenCallRealMethod();
        ChatInboundPipeline pipeline = new ChatInboundPipeline(contactClient, conversationClient, messageClient,
                deliveryTracker, bindingRepository, tenantChannelRepository, mediaStorage,
                inboundMessageOutboxService, inboundOutboxFeatureFlags);
        telegramService = new TelegramService(tenantChannelRepository, telegramApiClient, pipeline,
                new TelegramInboundAdapter(telegramApiClient, 20971520L), tenantStatusGuard, mediaStorage);
        ReflectionTestUtils.setField(telegramService, "webhookPublicBaseUrl", "https://nexus.example.com");
        ReflectionTestUtils.setField(telegramService, "webhookMaxConnections", 1);
        lenient().when(deliveryTracker.claimInboundEvent(anyString(), any())).thenReturn(true);
        lenient().when(tenantStatusGuard.isTenantActive(anyString())).thenReturn(true);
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
    void handleUpdate_outboxEnabled_usesOutboxAsTheOnlyMessageDedupeBoundary() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));
        when(inboundOutboxFeatureFlags.isEnabledFor(ChannelType.TELEGRAM)).thenReturn(true);
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-9");
        when(conversationClient.getOrCreateActiveConversation(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("conv-9");
        when(inboundMessageOutboxService.enqueue(eq("TELEGRAM"), eq(CHANNEL_ID),
                eq("telegram:channel-1:555:10"), any(SaveMessageRequest.class))).thenReturn(true);

        String messageId = telegramService.handleUpdate(CHANNEL_ID, updateWithText("chào qua outbox"), SECRET);

        assertThat(messageId).isEqualTo("telegram:channel-1:555:10");
        verify(inboundMessageOutboxService).enqueue(eq("TELEGRAM"), eq(CHANNEL_ID),
                eq("telegram:channel-1:555:10"), any(SaveMessageRequest.class));
        verify(deliveryTracker, never()).claimInboundEvent(CHANNEL_ID, "1");
        verify(messageClient, never()).saveMessage(any());
    }

    @Test
    void handleUpdate_hongGiuaChung_thiTraLaiQuyenXuLyDeTelegramGuiLaiDuoc() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));
        when(contactClient.getOrCreateGuestContact(any()))
                .thenThrow(new IllegalStateException("contact-service không phản hồi"));

        org.assertj.core.api.Assertions
                .assertThatThrownBy(() -> telegramService.handleUpdate(CHANNEL_ID, updateWithText("chào shop"), SECRET))
                .isInstanceOf(IllegalStateException.class);

        verify(deliveryTracker).releaseInboundEvent(CHANNEL_ID, "1");
    }

    @Test
    void handleUpdate_thanhCong_thiKhongTraLaiQuyenXuLy() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-9");
        when(conversationClient.getOrCreateActiveConversation(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("conv-9");
        when(messageClient.saveMessage(any())).thenReturn(Map.of("id", "msg-9"));

        telegramService.handleUpdate(CHANNEL_ID, updateWithText("chào shop"), SECRET);

        verify(deliveryTracker, never()).releaseInboundEvent(anyString(), any());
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
    void handleUpdate_updateTrungThiKhongLuuLanHai() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));
        when(deliveryTracker.claimInboundEvent(CHANNEL_ID, "1")).thenReturn(false);

        String result = telegramService.handleUpdate(CHANNEL_ID, updateWithText("chào shop"), SECRET);

        assertThat(result).isNull();
        verify(messageClient, never()).saveMessage(any());
        verify(contactClient, never()).getOrCreateGuestContact(any());
    }

    @Test
    void handleUpdate_tinNhanTuNhomThiTuChoiTuongMinh() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));

        TelegramUpdate updateNhom = TelegramUpdate.builder()
                .updateId(1L)
                .message(TelegramMessage.builder()
                        .messageId(10L)
                        .from(TelegramUser.builder().id(555L).firstName("Lan").build())
                        .chat(TelegramChat.builder().id(-100200300L).type("supergroup").build())
                        .text("cả nhóm ơi")
                        .build())
                .build();

        String result = telegramService.handleUpdate(CHANNEL_ID, updateNhom, SECRET);

        assertThat(result).isNull();
        verify(messageClient, never()).saveMessage(any());
        verify(deliveryTracker, never()).claimInboundEvent(anyString(), any());
    }

    @Test
    void handleUpdate_chatRiengThiVanXuLyBinhThuong() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));
        when(deliveryTracker.claimInboundEvent(anyString(), any())).thenReturn(true);
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-9");
        when(conversationClient.getOrCreateActiveConversation(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("conv-9");
        when(messageClient.saveMessage(any())).thenReturn(Map.of("id", "msg-9"));

        TelegramUpdate updateRieng = TelegramUpdate.builder()
                .updateId(1L)
                .message(TelegramMessage.builder()
                        .messageId(10L)
                        .from(TelegramUser.builder().id(555L).firstName("Lan").build())
                        .chat(TelegramChat.builder().id(555L).type("private").build())
                        .text("chào shop")
                        .build())
                .build();

        assertThat(telegramService.handleUpdate(CHANNEL_ID, updateRieng, SECRET)).isEqualTo("msg-9");
    }

    @Test
    void sendOutboundText_tachTinDaiTheoGioiHanCuaTelegram() {
        TenantChannel channel = telegramChannel(true);
        String tinDai = "x".repeat(9000);

        telegramService.sendOutboundText(channel, "555", tinDai, 0, null, null);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(telegramApiClient, org.mockito.Mockito.atLeast(2))
                .sendMessage(eq(BOT_TOKEN), eq("555"), captor.capture(), isNull());

        assertThat(captor.getAllValues()).allSatisfy(phan -> assertThat(phan.length()).isLessThanOrEqualTo(4096));
        assertThat(String.join("", captor.getAllValues())).isEqualTo(tinDai);
    }

    @Test
    void sendOutboundText_tinNganThiGuiNguyenMotLan() {
        TenantChannel channel = telegramChannel(true);

        telegramService.sendOutboundText(channel, "555", "Chào bạn", 0, null, null);

        verify(telegramApiClient).sendMessage(BOT_TOKEN, "555", "Chào bạn", null);
    }

    @Test
    void tachTin_uuTienNgatOChoXuongDong() {
        String doan = "a".repeat(4000) + "\n" + "b".repeat(200);

        java.util.List<String> phan = TelegramService.splitForTelegram(doan);

        assertThat(phan).hasSize(2);
        assertThat(phan.get(0)).isEqualTo("a".repeat(4000));
        assertThat(phan.get(1)).isEqualTo("b".repeat(200));
    }

    @Test
    void handleUpdate_secretTokenSaiThiTuChoi() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));

        assertThatThrownBy(() -> telegramService.handleUpdate(CHANNEL_ID, updateWithText("hello"), "sai-secret"))
                .isInstanceOf(InvalidWebhookSecretException.class)
                .hasMessageContaining("Secret token");

        verify(messageClient, never()).saveMessage(any());
    }

    @Test
    void handleUpdate_kenhChuaCoSecretThiTuChoiChuKhongBoQuaKiemTra() {
        TenantChannel chuaCoSecret = telegramChannel(true);
        chuaCoSecret.getConfig().remove(TelegramService.CONFIG_WEBHOOK_SECRET);
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(chuaCoSecret));

        assertThatThrownBy(() -> telegramService.handleUpdate(CHANNEL_ID, updateWithText("hello"), null))
                .isInstanceOf(InvalidWebhookSecretException.class)
                .hasMessageContaining("chưa có webhookSecret");

        verify(messageClient, never()).saveMessage(any());
    }

    @Test
    void recordInboundFailure_ghiDungKhoaLoiChuKhongLuuCaEntity() {
        telegramService.recordInboundFailure(CHANNEL_ID, "contact-service không truy cập được");

        verify(tenantChannelRepository).recordInboundError(
                eq(CHANNEL_ID), eq("contact-service không truy cập được"), anyLong());
        verify(tenantChannelRepository, never()).save(any());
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

        verify(tenantChannelRepository).clearInboundError(CHANNEL_ID);
        verify(tenantChannelRepository, never()).save(any());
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
        verify(tenantChannelRepository, never()).clearInboundError(anyString());
    }

    @Test
    void handleUpdate_tenantKhongHoatDongThiBoQuaMaKhongGhiLoiKenh() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));
        when(tenantStatusGuard.isTenantActive(TENANT_ID)).thenReturn(false);

        String messageId = telegramService.handleUpdate(CHANNEL_ID, updateWithText("chào shop"), SECRET);

        assertThat(messageId).isNull();
        verify(contactClient, never()).getOrCreateGuestContact(any());
        verify(conversationClient, never()).getOrCreateActiveConversation(anyString(), anyString(), anyString(), anyString());
        verify(messageClient, never()).saveMessage(any());
        // Không chiếm quyền xử lý update, và không ghi lỗi làm kênh trông như hỏng.
        verify(deliveryTracker, never()).claimInboundEvent(anyString(), any());
        verify(tenantChannelRepository, never()).recordInboundError(anyString(), anyString(), anyLong());
    }

    @Test
    void handleUpdate_secretSaiThiKhongHoiTrangThaiTenant() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));

        assertThatThrownBy(() -> telegramService.handleUpdate(CHANNEL_ID, updateWithText("chào"), "sai-secret"))
                .isInstanceOf(InvalidWebhookSecretException.class);
        verify(tenantStatusGuard, never()).isTenantActive(anyString());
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
        verify(telegramApiClient).setWebhook(eq(BOT_TOKEN), urlCaptor.capture(), secretCaptor.capture(), eq(1));

        assertThat(urlCaptor.getValue())
                .isEqualTo("https://nexus.example.com/api/v1/public/telegram/webhook/" + CHANNEL_ID);
        assertThat(secretCaptor.getValue()).isNotBlank();
        assertThat(channel.getConfig()).containsEntry(TelegramService.CONFIG_BOT_USERNAME, "nexus_support_bot");
        assertThat(channel.getConfig().get(TelegramService.CONFIG_WEBHOOK_SECRET))
                .isEqualTo(secretCaptor.getValue());
    }

    /** Config mới được dựng lại từ bản cũ; mất dấu vân tay là mất chặn trùng bot sau lần lưu kế tiếp. */
    @Test
    void registerWebhook_giuNguyenDauVanTayDanhTinh() {
        Map<String, Object> config = new HashMap<>();
        config.put(TelegramService.CONFIG_BOT_TOKEN, BOT_TOKEN);
        config.put(iuh.fit.channelservice.policy.ChannelConfigPolicies.IDENTITY_FINGERPRINT, "van-tay");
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

        assertThat(channel.getConfig())
                .containsEntry(iuh.fit.channelservice.policy.ChannelConfigPolicies.IDENTITY_FINGERPRINT, "van-tay");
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

        verify(telegramApiClient, never()).setWebhook(anyString(), anyString(), anyString(), anyInt());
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
        inOrder.verify(telegramApiClient).setWebhook(eq(BOT_TOKEN), anyString(), eq(SECRET), eq(1));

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

        verify(telegramApiClient).setWebhook(eq(BOT_TOKEN), anyString(), eq(SECRET), eq(1));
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
                .allowedUpdates(TelegramApiClient.ALLOWED_UPDATES)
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
                eq("https://nexus.example.com/api/v1/public/telegram/webhook/" + CHANNEL_ID), eq(SECRET), eq(1));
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

        verify(telegramApiClient, never()).setWebhook(anyString(), anyString(), anyString(), anyInt());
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

        telegramService.sendOutboundText(channel, "555", "Chào bạn", 0, null, null);

        verify(telegramApiClient).sendMessage(BOT_TOKEN, "555", "Chào bạn", null);
    }

    @Test
    void handleUpdate_ghiBindingTheoChatIdTruocKhiLuuTinNhan() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-9");
        when(conversationClient.getOrCreateActiveConversation(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("conv-9");
        when(messageClient.saveMessage(any())).thenReturn(Map.of("id", "msg-9"));
        TelegramUpdate update = TelegramUpdate.builder()
                .updateId(1L)
                .message(TelegramMessage.builder()
                        .messageId(10L)
                        .from(TelegramUser.builder().id(555L).firstName("Lan").build())
                        .chat(TelegramChat.builder().id(777L).type("private").build())
                        .text("chào shop")
                        .build())
                .build();

        telegramService.handleUpdate(CHANNEL_ID, update, SECRET);

        InOrder inOrder = inOrder(bindingRepository, messageClient);
        inOrder.verify(bindingRepository).upsert("conv-9", CHANNEL_ID, "777", "555");
        inOrder.verify(messageClient).saveMessage(any());
    }

    @Test
    void describeConnection_webhookConDungSoKetNoiCu_thiNhacKetNoiLai() {
        TenantChannel channel = telegramChannel(true);
        when(telegramApiClient.getWebhookInfo(BOT_TOKEN)).thenReturn(TelegramWebhookInfo.builder()
                .url("https://nexus.example.com/api/v1/public/telegram/webhook/" + CHANNEL_ID)
                .maxConnections(40)
                .build());

        TelegramConnectionResponse status = telegramService.describeConnection(channel);

        assertThat(status.isConnected()).isTrue();
        assertThat(status.getMessage()).contains("Kết nối lại");
    }

    @Test
    void describeConnection_soKetNoiDungCauHinhThiKhongNhac() {
        TenantChannel channel = telegramChannel(true);
        when(telegramApiClient.getWebhookInfo(BOT_TOKEN)).thenReturn(TelegramWebhookInfo.builder()
                .url("https://nexus.example.com/api/v1/public/telegram/webhook/" + CHANNEL_ID)
                .maxConnections(1)
                .allowedUpdates(TelegramApiClient.ALLOWED_UPDATES)
                .build());

        assertThat(telegramService.describeConnection(channel).getMessage()).isEqualTo("Webhook đang hoạt động.");
    }

    @Test
    void describeConnection_chuaDangKyNhanCamXuc_thiNhacKetNoiLai() {
        TenantChannel channel = telegramChannel(true);
        when(telegramApiClient.getWebhookInfo(BOT_TOKEN)).thenReturn(TelegramWebhookInfo.builder()
                .url("https://nexus.example.com/api/v1/public/telegram/webhook/" + CHANNEL_ID)
                .maxConnections(1)
                .allowedUpdates(java.util.List.of("message"))
                .build());

        TelegramConnectionResponse status = telegramService.describeConnection(channel);

        assertThat(status.isConnected()).isTrue();
        assertThat(status.getMessage()).contains("chưa nhận cảm xúc của khách").contains("Kết nối lại");
    }

    @Test
    void allowedUpdatesThieuHoacMacDinh_thiLaCauHinhCu() {
        assertThat(telegramService.isAllowedUpdatesOutdated(null)).isTrue();
        assertThat(telegramService.isAllowedUpdatesOutdated(java.util.List.of("message"))).isTrue();
        assertThat(telegramService.isAllowedUpdatesOutdated(java.util.List.of("message", "message_reaction")))
                .isFalse();
        assertThat(telegramService.isAllowedUpdatesOutdated(
                java.util.List.of("message", "message_reaction", "edited_message"))).isFalse();
    }

    private TelegramUpdate reactionUpdate(String chatType, TelegramUser user, String oldEmoji, String newEmoji) {
        return TelegramUpdate.builder()
                .updateId(50L)
                .messageReaction(TelegramMessageReactionUpdated.builder()
                        .chat(TelegramChat.builder().id(555L).type(chatType).build())
                        .messageId(10L)
                        .user(user)
                        .oldReaction(oldEmoji == null ? java.util.List.of()
                                : java.util.List.of(TelegramReactionType.builder().type("emoji").emoji(oldEmoji).build()))
                        .newReaction(newEmoji == null ? java.util.List.of()
                                : java.util.List.of(TelegramReactionType.builder().type("emoji").emoji(newEmoji).build()))
                        .build())
                .build();
    }

    @SuppressWarnings("unchecked")
    @Test
    void handleUpdate_camXucCuaKhach_thiApVaoTinGoc() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-9");
        when(messageClient.getMessageByChannelMessageId(TENANT_ID, "telegram:channel-1:555:10"))
                .thenReturn(Map.of("data", Map.of("id", "msg-10")));

        String result = telegramService.handleUpdate(CHANNEL_ID,
                reactionUpdate("private", TelegramUser.builder().id(555L).firstName("Lan").build(), "👍", "❤"),
                SECRET);

        assertThat(result).isNull();
        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(messageClient).setReaction(eq("msg-10"), body.capture());
        assertThat(body.getValue()).containsEntry("emoji", "❤").containsEntry("action", "react")
                .containsEntry("user_id", "contact-9");
        verify(messageClient, never()).saveMessage(any());
    }

    @Test
    void handleUpdate_camXucTuNhom_thiBoQua() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));

        telegramService.handleUpdate(CHANNEL_ID,
                reactionUpdate("supergroup", TelegramUser.builder().id(555L).build(), null, "👍"), SECRET);

        verify(messageClient, never()).setReaction(anyString(), any());
        verify(deliveryTracker, never()).claimInboundEvent(anyString(), any());
    }

    @Test
    void handleUpdate_camXucKhongRoNguoiTha_thiBoQua() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));

        telegramService.handleUpdate(CHANNEL_ID, reactionUpdate("private", null, null, "👍"), SECRET);

        verify(messageClient, never()).setReaction(anyString(), any());
        verify(contactClient, never()).getOrCreateGuestContact(any());
    }

    @Test
    void sendOutboundText_guiTiepTuPhanChuaGuiVaGhiTienDo() {
        String tinDai = "a".repeat(4000) + "\n" + "b".repeat(4000) + "\n" + "c".repeat(100);
        java.util.List<Integer> tienDo = new java.util.ArrayList<>();

        telegramService.sendOutboundText(telegramChannel(true), "555", tinDai, 1, tienDo::add, null);

        verify(telegramApiClient, never()).sendMessage(BOT_TOKEN, "555", "a".repeat(4000), null);
        verify(telegramApiClient).sendMessage(BOT_TOKEN, "555", "b".repeat(4000), null);
        verify(telegramApiClient).sendMessage(BOT_TOKEN, "555", "c".repeat(100), null);
        assertThat(tienDo).containsExactly(2, 3);
    }

    @Test
    void sendOutboundText_coReply_chiGanVaoPhanDauVaTraRefPhanDau() {
        String tinDai = "a".repeat(4000) + "\n" + "b".repeat(100);
        when(telegramApiClient.sendMessage(BOT_TOKEN, "555", "a".repeat(4000), 5L))
                .thenReturn(TelegramMessage.builder().messageId(100L).build());
        when(telegramApiClient.sendMessage(BOT_TOKEN, "555", "b".repeat(100), null))
                .thenReturn(TelegramMessage.builder().messageId(101L).build());

        String ref = telegramService.sendOutboundText(telegramChannel(true), "555", tinDai, 0, null, 5L);

        assertThat(ref).isEqualTo("555:100");
        verify(telegramApiClient).sendMessage(BOT_TOKEN, "555", "a".repeat(4000), 5L);
        verify(telegramApiClient).sendMessage(BOT_TOKEN, "555", "b".repeat(100), null);
    }

    @Test
    void sendOutboundText_guiTiepTuPhanSau_thiKhongGanReplyNua() {
        String tinDai = "a".repeat(4000) + "\n" + "b".repeat(100);
        when(telegramApiClient.sendMessage(BOT_TOKEN, "555", "b".repeat(100), null))
                .thenReturn(TelegramMessage.builder().messageId(101L).build());

        String ref = telegramService.sendOutboundText(telegramChannel(true), "555", tinDai, 1, null, 5L);

        assertThat(ref).isEqualTo("555:101");
        verify(telegramApiClient, never()).sendMessage(eq(BOT_TOKEN), eq("555"), anyString(), eq(5L));
    }

    @Test
    void sendOutboundText_telegramKhongTraTin_thiTraNull() {
        assertThat(telegramService.sendOutboundText(telegramChannel(true), "555", "Chào bạn", 0, null, null))
                .isNull();
    }

    private MessageAttachmentEvent outboundFile(String url, String name, String mimeType) {
        return MessageAttachmentEvent.builder().fileUrl(url).fileName(name).mimeType(mimeType).build();
    }

    @Test
    void sendOutboundAttachments_taiTuStorageVaGuiDungMethod() {
        when(mediaStorage.fetchForUpload("https://s3/a.png")).thenReturn(new MediaContent(new byte[] {1}, null));
        when(mediaStorage.fetchForUpload("https://s3/b.pdf")).thenReturn(new MediaContent(new byte[] {2}, null));
        when(telegramApiClient.sendMedia(eq(BOT_TOKEN), eq("sendPhoto"), eq("photo"), eq("555"), any(),
                eq("a.png"), eq("image/png"))).thenReturn(TelegramMessage.builder().messageId(300L).build());
        java.util.List<Integer> tienDo = new java.util.ArrayList<>();

        String ref = telegramService.sendOutboundAttachments(telegramChannel(true), "555", java.util.List.of(
                outboundFile("https://s3/a.png", "a.png", "image/png"),
                outboundFile("https://s3/b.pdf", "b.pdf", "application/pdf")), 0, tienDo::add);

        assertThat(ref).isEqualTo("555:300");
        verify(telegramApiClient).sendMedia(eq(BOT_TOKEN), eq("sendDocument"), eq("document"), eq("555"), any(),
                eq("b.pdf"), eq("application/pdf"));
        assertThat(tienDo).containsExactly(1, 2);
    }

    @Test
    void sendOutboundAttachments_guiLai_thiBoQuaFileDaGui() {
        when(mediaStorage.fetchForUpload("https://s3/b.pdf")).thenReturn(new MediaContent(new byte[] {2}, null));

        telegramService.sendOutboundAttachments(telegramChannel(true), "555", java.util.List.of(
                outboundFile("https://s3/a.png", "a.png", "image/png"),
                outboundFile("https://s3/b.pdf", "b.pdf", "application/pdf")), 1, null);

        verify(mediaStorage, never()).fetchForUpload("https://s3/a.png");
        verify(telegramApiClient).sendMedia(eq(BOT_TOKEN), eq("sendDocument"), eq("document"), eq("555"), any(),
                eq("b.pdf"), eq("application/pdf"));
    }

    @Test
    void sendOutboundAttachments_khongCoMime_thiDungContentTypeKhiTai() {
        when(mediaStorage.fetchForUpload("https://s3/v")).thenReturn(
                new MediaContent(new byte[] {1}, "video/MP4; codecs=avc1"));

        telegramService.sendOutboundAttachments(telegramChannel(true), "555",
                java.util.List.of(outboundFile("https://s3/v", "clip", null)), 0, null);

        verify(telegramApiClient).sendMedia(eq(BOT_TOKEN), eq("sendVideo"), eq("video"), eq("555"), any(),
                eq("clip"), eq("video/mp4"));
    }

    @Test
    void sendOutboundAttachments_anhBiTuChoi400_thiGuiLaiDangDocument() {
        when(mediaStorage.fetchForUpload("https://s3/a.png")).thenReturn(new MediaContent(new byte[] {1}, null));
        when(telegramApiClient.sendMedia(eq(BOT_TOKEN), eq("sendPhoto"), eq("photo"), eq("555"), any(), any(),
                any())).thenThrow(new TelegramApiException("PHOTO_INVALID_DIMENSIONS", 400));
        when(telegramApiClient.sendMedia(eq(BOT_TOKEN), eq("sendDocument"), eq("document"), eq("555"), any(),
                any(), any())).thenReturn(TelegramMessage.builder().messageId(301L).build());

        String ref = telegramService.sendOutboundAttachments(telegramChannel(true), "555",
                java.util.List.of(outboundFile("https://s3/a.png", "a.png", "image/png")), 0, null);

        assertThat(ref).isEqualTo("555:301");
    }

    @Test
    void sendOutboundAttachments_anhLoiKhac400_thiNemLai() {
        when(mediaStorage.fetchForUpload("https://s3/a.png")).thenReturn(new MediaContent(new byte[] {1}, null));
        when(telegramApiClient.sendMedia(eq(BOT_TOKEN), eq("sendPhoto"), eq("photo"), eq("555"), any(), any(),
                any())).thenThrow(new TelegramApiException("Forbidden: bot was blocked by the user", 403));
        TenantChannel channel = telegramChannel(true);
        java.util.List<MessageAttachmentEvent> files =
                java.util.List.of(outboundFile("https://s3/a.png", "a.png", "image/png"));

        assertThatThrownBy(() -> telegramService.sendOutboundAttachments(channel, "555", files, 0, null))
                .isInstanceOf(TelegramApiException.class);
        verify(telegramApiClient, never()).sendMedia(anyString(), eq("sendDocument"), anyString(), anyString(),
                any(), any(), any());
    }

    @Test
    void sendOutboundAttachments_thieuFileUrl_thiLoiVinhVien() {
        TenantChannel channel = telegramChannel(true);
        java.util.List<MessageAttachmentEvent> files = java.util.List.of(outboundFile(" ", "a.png", "image/png"));

        assertThatThrownBy(() -> telegramService.sendOutboundAttachments(channel, "555", files, 0, null))
                .isInstanceOf(MediaTransferException.class)
                .satisfies(ex -> assertThat(iuh.fit.channelservice.util.FailureClassifier.isPermanentFailure(ex))
                        .isTrue());
    }

    @Test
    void sendOutboundAttachments_danhSachRong_thiKhongGuiGi() {
        assertThat(telegramService.sendOutboundAttachments(telegramChannel(true), "555", java.util.List.of(), 0,
                null)).isNull();
        verifyNoInteractions(mediaStorage);
    }

    @Test
    void sendOutboundReaction_goiTelegramBangTokenCuaKenh() {
        telegramService.sendOutboundReaction(telegramChannel(true), "555", 10L, "👍");
        telegramService.sendOutboundReaction(telegramChannel(true), "555", 11L, null);

        verify(telegramApiClient).setMessageReaction(BOT_TOKEN, "555", 10L, "👍");
        verify(telegramApiClient).setMessageReaction(BOT_TOKEN, "555", 11L, null);
    }

    @Test
    void sendOutboundText_tinNganCungGhiTienDo() {
        java.util.List<Integer> tienDo = new java.util.ArrayList<>();

        telegramService.sendOutboundText(telegramChannel(true), "555", "Chào bạn", 0, tienDo::add, null);

        assertThat(tienDo).containsExactly(1);
    }

    @Test
    void tachTin_khongCatDoiEmoji() {
        String doan = "x".repeat(4095) + "😀" + "y".repeat(10);

        java.util.List<String> phan = TelegramService.splitForTelegram(doan);

        assertThat(String.join("", phan)).isEqualTo(doan);
        assertThat(phan).allSatisfy(p -> {
            assertThat(Character.isHighSurrogate(p.charAt(p.length() - 1))).isFalse();
            assertThat(Character.isLowSurrogate(p.charAt(0))).isFalse();
        });
    }

    @Test
    void handleUpdate_lenhStartTranThiBoQua() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));

        assertThat(telegramService.handleUpdate(CHANNEL_ID, updateWithText("/start"), SECRET)).isNull();

        verify(contactClient, never()).getOrCreateGuestContact(any());
        verify(deliveryTracker, never()).claimInboundEvent(anyString(), any());
    }

    @Test
    void handleUpdate_lenhStartKemTenBotThiCungBoQua() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));

        assertThat(telegramService.handleUpdate(CHANNEL_ID, updateWithText(" /start@nexus_support_bot "), SECRET))
                .isNull();

        verify(messageClient, never()).saveMessage(any());
    }

    @Test
    void handleUpdate_lenhStartKemThamSoThiVanLuu() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-9");
        when(conversationClient.getOrCreateActiveConversation(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("conv-9");
        when(messageClient.saveMessage(any())).thenReturn(Map.of("id", "msg-9"));

        telegramService.handleUpdate(CHANNEL_ID, updateWithText("/start khuyen-mai-thang-9"), SECRET);

        ArgumentCaptor<SaveMessageRequest> captor = ArgumentCaptor.forClass(SaveMessageRequest.class);
        verify(messageClient).saveMessage(captor.capture());
        assertThat(captor.getValue().getContent()).isEqualTo("/start khuyen-mai-thang-9");
    }

    @Test
    void handleUpdate_thieuHeaderSecretThiTuChoi() {
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(true)));

        assertThatThrownBy(() -> telegramService.handleUpdate(CHANNEL_ID, updateWithText("hello"), null))
                .isInstanceOf(InvalidWebhookSecretException.class);
    }

    @Test
    void unregisterWebhookByToken_goDungTokenDuocChiDinh() {
        assertThat(telegramService.unregisterWebhookByToken("999:tokencu", CHANNEL_ID)).isTrue();

        verify(telegramApiClient).deleteWebhook("999:tokencu");
    }

    @Test
    void unregisterWebhookByToken_telegramTuChoiThiTraFalseChuKhongNem() {
        doThrow(new TelegramApiException("Unauthorized", 401)).when(telegramApiClient).deleteWebhook("999:tokencu");

        assertThat(telegramService.unregisterWebhookByToken("999:tokencu", CHANNEL_ID)).isFalse();
    }
}
