package iuh.fit.channelservice.listener;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.MessageStatusNotifier;
import iuh.fit.channelservice.dto.response.ApiResponse;
import iuh.fit.channelservice.dto.response.ContactChannelResponse;
import iuh.fit.channelservice.dto.response.ConversationDetailResponse;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.ChannelConversationBinding;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.outbound.ChatChannelSenders;
import iuh.fit.channelservice.outbound.TelegramChatSender;
import iuh.fit.channelservice.repository.ChannelConversationBindingRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.service.ChannelDeliveryTracker;
import iuh.fit.channelservice.service.FacebookService;
import iuh.fit.channelservice.service.TelegramService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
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
    private ChannelConversationBindingRepository bindingRepository;
    @Mock
    private TelegramService telegramService;
    @Mock
    private ChannelDeliveryTracker deliveryTracker;
    @Mock
    private MessageStatusNotifier statusNotifier;
    @Mock
    private MessageClient messageClient;
    @Mock
    private FacebookService facebookService;

    private OutboundMessageListener listener() {
        when(deliveryTracker.claimOutbound(anyString(), any())).thenReturn(true);
        return newListener();
    }

    private OutboundMessageListener newListener() {
        // Sender thật bọc TelegramService giả: các verify trên telegramService bên dưới vẫn
        // kiểm tra đúng những gì thực sự được gửi ra Telegram.
        ChatChannelSenders senders = new ChatChannelSenders(List.of(new TelegramChatSender(telegramService)));
        return new OutboundMessageListener(objectMapper, conversationClient, contactClient,
                tenantChannelRepository, bindingRepository, senders, deliveryTracker, statusNotifier, messageClient,
                facebookService);
    }

    private String event(String senderType, boolean internal, String content) {
        return """
                {"messageId":"m1","conversationId":"%s","tenantId":"%s","content":"%s",
                 "senderType":"%s","senderId":"agent-1","isInternal":%s}
                """.formatted(CONVERSATION_ID, TENANT_ID, content, senderType, internal);
    }

    private String eventWithAttachments(String content, int attachmentCount) {
        return """
                {"messageId":"m1","conversationId":"%s","tenantId":"%s","content":"%s",
                 "senderType":"AGENT","senderId":"agent-1","isInternal":false,
                 "messageType":"MEDIA","attachmentCount":%d}
                """.formatted(CONVERSATION_ID, TENANT_ID, content, attachmentCount);
    }

    private ConversationDetailResponse conversation(String channelType, String channelId) {
        return ConversationDetailResponse.builder()
                .id(CONVERSATION_ID)
                .tenantId(TENANT_ID)
                .contactId(CONTACT_ID)
                .channelType(channelType)
                .channelId(channelId)
                .build();
    }

    private void stubConversation(ConversationDetailResponse conversation) {
        when(conversationClient.getConversationById(CONVERSATION_ID))
                .thenReturn(ApiResponse.<ConversationDetailResponse>builder().status(200).data(conversation).build());
    }

    private TenantChannel telegramChannel(String tenantId, boolean active) {
        return TenantChannel.builder()
                .id(CHANNEL_ID)
                .tenantId(tenantId)
                .channelType(ChannelType.TELEGRAM)
                .isActive(active)
                .build();
    }

    private void stubTelegramConversation() {
        stubConversation(conversation("TELEGRAM", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(TENANT_ID, true)));
        when(contactClient.getContactChannels(CONTACT_ID, TENANT_ID)).thenReturn(List.of(
                ContactChannelResponse.builder().channelType("WEB_WIDGET").externalUserId("guest-abc").build(),
                ContactChannelResponse.builder().channelType("TELEGRAM").externalUserId("555").build()));
    }

    private TenantChannel kenhDich() {
        return argThat(c -> c != null && CHANNEL_ID.equals(c.getId()));
    }

    @Test
    void guiTinNhanCuaAgentRaTelegram() {
        stubTelegramConversation();

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(telegramService).sendOutboundText(any(TenantChannel.class), eq("555"), eq("Chào bạn"), anyInt(), any());
    }

    @Test
    void guiThanhCong_thiGhiNhanDaGuiVaBaoChoAgent() {
        stubTelegramConversation();

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(deliveryTracker).markSent(eq("m1"), kenhDich(), eq("555"));
        verify(statusNotifier).delivered("m1");
    }

    @Test
    void boQuaTinNhanCuaKhach() {
        listener().onMessage(event("CUSTOMER", false, "hello"));

        verifyNoInteractions(conversationClient);
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
    }

    @Test
    void boQuaGhiChuNoiBoDeKhongLoRaKhachHang() {
        listener().onMessage(event("AGENT", true, "khách này khó tính"));

        verifyNoInteractions(conversationClient);
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
    }

    @Test
    void boQuaTinKhongCoChuCungKhongCoFile() {
        listener().onMessage(event("AGENT", false, ""));

        verifyNoInteractions(conversationClient);
    }

    @Test
    void payloadHong_thiBoQuaChuKhongNemDeKhoiKetQueue() {
        newListener().onMessage("{ dinh dang khong phai JSON");

        verifyNoInteractions(conversationClient);
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
    }

    @Test
    void kenhKhongPhaiTelegram_thiKhongGhiGiVaoSoGuiTelegram() {
        stubConversation(conversation("WEB_WIDGET", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(TenantChannel.builder()
                .id(CHANNEL_ID)
                .channelType(ChannelType.WEB_WIDGET)
                .isActive(true)
                .build()));

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(deliveryTracker, never()).claimOutbound(anyString(), any());
        verify(deliveryTracker, never()).markSkipped(anyString(), anyString());
        verifyNoInteractions(statusNotifier);
    }

    @Test
    void boQuaKhiConversationChuaGanChannelId() {
        stubConversation(conversation("TELEGRAM", null));

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(deliveryTracker, never()).claimOutbound(anyString(), any());
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
    }

    @Test
    void kenhTelegramDaBiXoa_thiGhiNhanVaBaoAgent() {
        stubConversation(conversation("TELEGRAM", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.empty());

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(deliveryTracker).markSkipped(eq("m1"), contains("Không tìm thấy kênh"));
        verify(statusNotifier).failed("m1");
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
    }

    /** Kênh đã xoá cứng và conversation thuộc kênh không gửi ra ngoài (email): không đụng tới sổ gửi. */
    @Test
    void kenhDaBiXoaCuaLoaiKhongCoSender_thiKhongGhiGi() {
        stubConversation(conversation("EMAIL", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.empty());

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(deliveryTracker, never()).claimOutbound(anyString(), any());
        verifyNoInteractions(statusNotifier);
    }

    @Test
    void kenhDaBiXoaVaLoaiKenhLa_thiKhongGhiGi() {
        stubConversation(conversation("KENH_LA", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.empty());

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(deliveryTracker, never()).claimOutbound(anyString(), any());
        verifyNoInteractions(statusNotifier);
    }

    /** Lý do bỏ qua hiển thị cho agent, không được đổi chữ khi tổng quát hoá pipeline. */
    @Test
    void lyDoBoQuaGiuNguyenVanBanCu() {
        stubTelegramConversation();

        listener().onMessage(eventWithAttachments("", 1));

        verify(deliveryTracker).markSkipped("m1", "Chưa hỗ trợ gửi file đính kèm ra Telegram");
    }

    @Test
    void conversationDaXoa_thiBoQuaKhongGhiNhan() {
        when(conversationClient.getConversationById(CONVERSATION_ID)).thenThrow(feignError(400));

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(deliveryTracker, never()).claimOutbound(anyString(), any());
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
    }

    @Test
    void boQuaKhiKenhThuocTenantKhacVoiConversation() {
        stubConversation(conversation("TELEGRAM", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID))
                .thenReturn(Optional.of(telegramChannel("tenant-khac", true)));

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
        verify(statusNotifier).failed("m1");
    }

    @Test
    void kenhDangTamDung_thiBaoAgentTinKhongToi() {
        stubConversation(conversation("TELEGRAM", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID))
                .thenReturn(Optional.of(telegramChannel(TENANT_ID, false)));

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(deliveryTracker).markSkipped(eq("m1"), contains("tạm dừng"));
        verify(statusNotifier).failed("m1");
    }

    @Test
    void tinChiCoFileDinhKem_thiBaoAgentKhongGuiDuoc() {
        stubTelegramConversation();

        listener().onMessage(eventWithAttachments("", 1));

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
        verify(deliveryTracker).markSkipped(eq("m1"), contains("file"));
        verify(statusNotifier).failed("m1");
    }

    @Test
    void tinCoCaChuVaFile_thiVanGuiPhanChu() {
        stubTelegramConversation();

        listener().onMessage(eventWithAttachments("Xem file giúp mình", 2));

        verify(telegramService).sendOutboundText(any(TenantChannel.class), eq("555"), eq("Xem file giúp mình"), anyInt(), any());
        verify(statusNotifier).delivered("m1");
    }

    @Test
    void lanGiaoLai_guiTiepTuPhanChuaGui() {
        stubTelegramConversation();
        when(deliveryTracker.sentParts("m1")).thenReturn(1);

        listener().onMessage(event("AGENT", false, "Tin dai"));

        verify(telegramService).sendOutboundText(any(TenantChannel.class), eq("555"), eq("Tin dai"), eq(1), any());
    }

    @Test
    void instanceKhacDaNhanViec_thiKhongGuiLanHai() {
        stubTelegramConversation();
        when(deliveryTracker.claimOutbound(anyString(), any())).thenReturn(false);

        newListener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
        verify(deliveryTracker, never()).markSent(anyString(), any(), any());
        verifyNoInteractions(contactClient);
    }

    @Test
    void loiTamThoiTruocKhiGianhViec_thiNemDeThuLaiVaKhongDeLaiBanGhi() {
        when(conversationClient.getConversationById(CONVERSATION_ID)).thenThrow(feignError(500));
        OutboundMessageListener listener = listener();
        String payload = event("AGENT", false, "Chào bạn");

        assertThatThrownBy(() -> listener.onMessage(payload)).isInstanceOf(RuntimeException.class);

        verify(deliveryTracker, never()).claimOutbound(anyString(), any());
        verify(deliveryTracker, never()).markFailed(anyString(), any(), any(), anyString());
    }

    @Test
    void quaNhieuYeuCau_thiVanCoiLaLoiTamThoi() {
        when(conversationClient.getConversationById(CONVERSATION_ID)).thenThrow(feignError(429));
        OutboundMessageListener listener = listener();
        String payload = event("AGENT", false, "Chào bạn");

        assertThatThrownBy(() -> listener.onMessage(payload)).isInstanceOf(RuntimeException.class);

        verify(deliveryTracker, never()).markSkipped(anyString(), anyString());
    }

    @Test
    void loiTraCuuKenh_thiNemDeThuLaiVaKhongDeLaiBanGhi() {
        stubConversation(conversation("TELEGRAM", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenThrow(new IllegalStateException("Mất kết nối database"));
        OutboundMessageListener listener = listener();
        String payload = event("AGENT", false, "Chào bạn");

        assertThatThrownBy(() -> listener.onMessage(payload)).isInstanceOf(RuntimeException.class);

        verify(deliveryTracker, never()).claimOutbound(anyString(), any());
    }

    @Test
    void loiTamThoiSauKhiGianhViec_thiGhiNhanFailedChuKhongDeKetPending() {
        stubTelegramConversation();
        when(contactClient.getContactChannels(CONTACT_ID, TENANT_ID)).thenThrow(feignError(500));
        OutboundMessageListener listener = listener();
        String payload = event("AGENT", false, "Chào bạn");

        assertThatThrownBy(() -> listener.onMessage(payload)).isInstanceOf(RuntimeException.class);

        verify(deliveryTracker).markFailed(eq("m1"), kenhDich(), isNull(), anyString());
        verify(deliveryTracker, never()).markSent(anyString(), any(), any());
        verify(statusNotifier, never()).failed(anyString());
    }

    @Test
    void guiThatBai_thiGhiNhanVaNemLaiDeQueueThuLai() {
        stubTelegramConversation();
        doThrow(new RuntimeException("Telegram down"))
                .when(telegramService).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
        OutboundMessageListener listener = listener();
        String payload = event("AGENT", false, "Chào bạn");

        assertThatThrownBy(() -> listener.onMessage(payload))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Telegram down");

        verify(deliveryTracker).markFailed(eq("m1"), kenhDich(), eq("555"), contains("Telegram down"));
        verify(statusNotifier, never()).failed(anyString());
    }

    @Test
    void khachChanBot_thiKhongThuLaiVaBaoAgentNgay() {
        stubTelegramConversation();
        doThrow(new TelegramApiException("Telegram từ chối yêu cầu sendMessage: Forbidden: bot was blocked by the user", 403))
                .when(telegramService).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(deliveryTracker).markSkipped(eq("m1"), contains("blocked"));
        verify(statusNotifier).failed("m1");
        verify(deliveryTracker, never()).markFailed(anyString(), any(), any(), anyString());
    }

    @Test
    void telegramBaoQuaTai_thiThuLai() {
        stubTelegramConversation();
        doThrow(new TelegramApiException("Telegram từ chối yêu cầu sendMessage: Too Many Requests", 429, 5))
                .when(telegramService).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
        OutboundMessageListener listener = listener();
        String payload = event("AGENT", false, "Chào bạn");

        assertThatThrownBy(() -> listener.onMessage(payload)).isInstanceOf(TelegramApiException.class);

        verify(deliveryTracker).markFailed(eq("m1"), kenhDich(), eq("555"), anyString());
        verify(deliveryTracker, never()).markSkipped(anyString(), anyString());
    }

    private ChannelConversationBinding binding(String channelId, String chatId) {
        return ChannelConversationBinding.builder()
                .conversationId(CONVERSATION_ID)
                .channel(TenantChannel.builder().id(channelId).build())
                .externalChatId(chatId)
                .build();
    }

    @Test
    void coBinding_thiGuiTheoBindingVaKhongTraContact() {
        stubTelegramConversation();
        when(bindingRepository.findWithChannel(CONVERSATION_ID))
                .thenReturn(Optional.of(binding(CHANNEL_ID, "777")));

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(telegramService).sendOutboundText(any(TenantChannel.class), eq("777"), eq("Chào bạn"), anyInt(), any());
        verifyNoInteractions(contactClient);
    }

    @Test
    void khongCoBindingVaContactCoHaiDinhDanhTelegram_thiKhongGui() {
        stubTelegramConversation();
        when(contactClient.getContactChannels(CONTACT_ID, TENANT_ID)).thenReturn(List.of(
                ContactChannelResponse.builder().channelType("TELEGRAM").externalUserId("555").build(),
                ContactChannelResponse.builder().channelType("TELEGRAM").externalUserId("666").build()));

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
        verify(deliveryTracker).markSkipped(eq("m1"), contains("nhiều định danh"));
        verify(statusNotifier).failed("m1");
    }

    @Test
    void khongCoBindingVaContactCoMotDinhDanh_thiGuiVaGhiBinding() {
        stubTelegramConversation();

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(bindingRepository).upsert(CONVERSATION_ID, CHANNEL_ID, "555", "555");
        verify(telegramService).sendOutboundText(any(TenantChannel.class), eq("555"), eq("Chào bạn"), anyInt(), any());
    }

    @Test
    void bindingTroSangKenhKhacVoiConversation_thiKhongGui() {
        stubTelegramConversation();
        when(bindingRepository.findWithChannel(CONVERSATION_ID))
                .thenReturn(Optional.of(binding("kenh-khac", "777")));

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
        verify(deliveryTracker).markSkipped(eq("m1"), anyString());
    }

    private feign.FeignException feignError(int status) {
        feign.Request request = feign.Request.create(feign.Request.HttpMethod.GET,
                "http://conversation-service/api/v1/conversations/" + CONVERSATION_ID,
                java.util.Map.of(), null, java.nio.charset.StandardCharsets.UTF_8, null);
        feign.Response response = feign.Response.builder()
                .status(status)
                .reason("loi gia lap")
                .request(request)
                .headers(java.util.Map.of())
                .build();
        return feign.FeignException.errorStatus("ConversationClient#getConversationById(String)", response);
    }
}
