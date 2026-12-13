package iuh.fit.channelservice.listener;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.MessageStatusNotifier;
import iuh.fit.channelservice.dto.event.MessageCreatedEvent;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.dto.response.ApiResponse;
import iuh.fit.channelservice.dto.response.ContactChannelResponse;
import iuh.fit.channelservice.dto.response.ConversationDetailResponse;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.exception.KnowledgeMediaDownloadException;
import iuh.fit.channelservice.exception.ZaloBotApiException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.ChannelConversationBinding;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.outbound.CampaignDeliveryReporter;
import iuh.fit.channelservice.outbound.CampaignFailureCode;
import iuh.fit.channelservice.outbound.ChatChannelSender;
import iuh.fit.channelservice.outbound.ChatChannelSenders;
import iuh.fit.channelservice.outbound.FacebookChatSender;
import iuh.fit.channelservice.outbound.ReactionSyncService;
import iuh.fit.channelservice.outbound.TelegramChatSender;
import iuh.fit.channelservice.outbound.ZaloBotChatSender;
import iuh.fit.channelservice.repository.ChannelConversationBindingRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.service.ChannelDeliveryTracker;
import iuh.fit.channelservice.service.ChannelKnowledgeMediaService;
import iuh.fit.channelservice.service.FacebookService;
import iuh.fit.channelservice.service.PrivateChatAttachmentService;
import iuh.fit.channelservice.service.TelegramService;
import iuh.fit.channelservice.service.ZaloBotService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OutboundMessageListenerTest {
    @Test
    void checksChannelRestrictionsBeforeOutboundDelivery() {
        var office = List.of(MessageAttachmentEvent.builder().fileName("report.xlsx")
                .mimeType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet").build());
        var pdf = List.of(MessageAttachmentEvent.builder().fileName("report.pdf").mimeType("application/pdf").build());
        var webm = List.of(MessageAttachmentEvent.builder().fileName("recording.webm").mimeType("video/webm").build());
        assertThat(OutboundMessageListener.unsupportedAgentAttachments("facebook", office)).isNull();
        assertThat(OutboundMessageListener.unsupportedAgentAttachments("instagram", office)).contains("Instagram");
        assertThat(OutboundMessageListener.unsupportedAgentAttachments("instagram", pdf)).isNull();
        assertThat(OutboundMessageListener.unsupportedAgentAttachments("zalo_bot", office)).isNull();
        assertThat(OutboundMessageListener.unsupportedAgentAttachments("zalo_bot", webm)).contains("Zalo");
        assertThat(OutboundMessageListener.unsupportedAgentAttachments("telegram", webm)).isNull();
    }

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
    private ZaloBotService zaloService;
    @Mock
    private ChannelDeliveryTracker deliveryTracker;
    @Mock
    private MessageStatusNotifier statusNotifier;
    @Mock
    private MessageClient messageClient;
    @Mock
    private FacebookService facebookService;
    @Mock
    private iuh.fit.channelservice.service.InstagramService instagramService;
    @Mock
    private ChannelKnowledgeMediaService knowledgeMediaService;
    @Mock
    private CampaignDeliveryReporter campaignDeliveryReporter;
    @Mock
    private PrivateChatAttachmentService privateChatAttachments;

    private OutboundMessageListener listener() {
        when(deliveryTracker.claimOutbound(anyString(), any())).thenReturn(true);
        return newListener();
    }

    private OutboundMessageListener newListener() {
        when(knowledgeMediaService.outboundAttachments(any())).thenReturn(List.of());
        // Sender thật bọc TelegramService giả: các verify trên telegramService bên dưới vẫn
        // kiểm tra đúng những gì thực sự được gửi ra Telegram.
        ChatChannelSenders senders = new ChatChannelSenders(List.of(
                new TelegramChatSender(telegramService), new FacebookChatSender(facebookService),
                new iuh.fit.channelservice.outbound.InstagramChatSender(instagramService), new ZaloBotChatSender(zaloService)));
        return new OutboundMessageListener(objectMapper, conversationClient, contactClient,
                tenantChannelRepository, bindingRepository, senders, deliveryTracker, statusNotifier, messageClient,
                facebookService, new ReactionSyncService(messageClient), knowledgeMediaService,
                campaignDeliveryReporter, privateChatAttachments);
    }

    private OutboundMessageListener listenerWithTextOnlyTelegram() {
        when(deliveryTracker.claimOutbound(anyString(), any())).thenReturn(true);
        when(knowledgeMediaService.outboundAttachments(any())).thenReturn(List.of());
        ChatChannelSender textOnly = new ChatChannelSender() {
            @Override
            public ChannelType type() {
                return ChannelType.TELEGRAM;
            }

            @Override
            public String displayName() {
                return "Telegram";
            }

            @Override
            public String sendText(TenantChannel channel, String recipientExternalId, String text,
                    int alreadySentParts, java.util.function.IntConsumer onPartSent) {
                return telegramService.sendOutboundText(channel, recipientExternalId, text, alreadySentParts,
                        onPartSent, null);
            }
        };
        return new OutboundMessageListener(objectMapper, conversationClient, contactClient,
                tenantChannelRepository, bindingRepository, new ChatChannelSenders(List.of(textOnly)),
                deliveryTracker, statusNotifier, messageClient, facebookService, new ReactionSyncService(messageClient),
                knowledgeMediaService, campaignDeliveryReporter, privateChatAttachments);
    }

    private String eventWithAttachmentList(String content) {
        return """
                {"messageId":"m1","conversationId":"%s","tenantId":"%s","content":"%s",
                 "senderType":"AGENT","senderId":"agent-1","isInternal":false,
                 "messageType":"MEDIA","attachmentCount":1,
                 "attachments":[{"file_name":"a.pdf","mime_type":"application/pdf",
                 "file_url":"https://bucket.s3.amazonaws.com/a.pdf"}]}
                """.formatted(CONVERSATION_ID, TENANT_ID, content);
    }

    private String event(String senderType, boolean internal, String content) {
        return """
                {"messageId":"m1","conversationId":"%s","tenantId":"%s","content":"%s",
                 "senderType":"%s","senderId":"agent-1","isInternal":%s}
                """.formatted(CONVERSATION_ID, TENANT_ID, content, senderType, internal);
    }

    private String campaignEvent(String content) {
        return """
                {"messageId":"m1","conversationId":"%s","tenantId":"%s","content":"%s",
                 "senderType":"AGENT","senderId":"system:campaign:camp-1","isInternal":false}
                """.formatted(CONVERSATION_ID, TENANT_ID, content);
    }

    private static MessageCreatedEvent tuChienDich() {
        return argThat(e -> e != null && "system:campaign:camp-1".equals(e.getSenderId())
                && CONVERSATION_ID.equals(e.getConversationId()));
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

    private void stubKnowledgeAttachments(int number) {
        when(knowledgeMediaService.outboundAttachments(any())).thenReturn(java.util.stream.IntStream.range(0, number)
                .mapToObj(i -> MessageAttachmentEvent.builder()
                        .knowledgeMediaRef(new MessageAttachmentEvent.KnowledgeMediaRef("m1", "asset-" + i))
                        .mimeType("image/png").fileName("image.png").build()).toList());
    }

    @Test
    void knowledgeMediaRetryResumesTextAndAttachmentsFromSeparateCheckpoints() {
        stubTelegramConversation();
        var listener = listener();
        stubKnowledgeAttachments(2);
        var textSent = new java.util.concurrent.atomic.AtomicInteger();
        var imagesSent = new java.util.concurrent.atomic.AtomicInteger();
        when(deliveryTracker.mediaProgress("m1")).thenAnswer(call -> Optional.of(
                new ChannelDeliveryTracker.MediaProgress(textSent.get(), imagesSent.get())));
        org.mockito.Mockito.doAnswer(call -> { textSent.set(call.getArgument(1)); return null; })
                .when(deliveryTracker).markTextPartSent(eq("m1"), anyInt());
        org.mockito.Mockito.doAnswer(call -> { imagesSent.set(call.getArgument(1)); return null; })
                .when(deliveryTracker).markAttachmentSent(eq("m1"), anyInt());
        when(telegramService.sendOutboundText(any(), eq("555"), eq("SOLID"), eq(0), any(), any()))
                .thenAnswer(call -> { ((IntConsumer) call.getArgument(4)).accept(1); return "555:1"; });
        when(telegramService.sendOutboundAttachments(any(), eq("555"), any(), eq(0), any()))
                .thenAnswer(call -> {
                    ((IntConsumer) call.getArgument(4)).accept(1);
                    throw new KnowledgeMediaDownloadException("temporary media read failure", 503);
                });
        when(telegramService.sendOutboundAttachments(any(), eq("555"), any(), eq(1), any()))
                .thenAnswer(call -> { ((IntConsumer) call.getArgument(4)).accept(2); return "555:3"; });

        String message = event("BOT", false, "SOLID");
        assertThatThrownBy(() -> listener.onMessage(message)).isInstanceOf(KnowledgeMediaDownloadException.class);
        listener.onMessage(message);

        verify(telegramService, times(1)).sendOutboundText(any(), eq("555"), eq("SOLID"), eq(0), any(), any());
        verify(telegramService).sendOutboundText(any(), eq("555"), eq("SOLID"), eq(1), any(), any());
        verify(telegramService).sendOutboundAttachments(any(), eq("555"), any(), eq(1), any());
        verify(statusNotifier).delivered("m1");
    }

    private OutboundMessageListener zaloKnowledgeListener() {
        stubConversation(conversation("ZALO_BOT", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(TenantChannel.builder()
                .id(CHANNEL_ID).tenantId(TENANT_ID).channelType(ChannelType.ZALO_BOT).isActive(true).build()));
        when(contactClient.getContactChannels(CONTACT_ID, TENANT_ID)).thenReturn(List.of(
                ContactChannelResponse.builder().channelType("ZALO_BOT").externalUserId("zalo-user").build()));
        var listener = listener();
        stubKnowledgeAttachments(1);
        when(deliveryTracker.mediaProgress("m1"))
                .thenReturn(Optional.of(new ChannelDeliveryTracker.MediaProgress(0, 0)));
        return listener;
    }

    @Test
    void zaloSendsTextSeparatelyWhenKnowledgeReadFailsBeforeUpload() {
        var listener = zaloKnowledgeListener();
        when(zaloService.sendOutboundAttachments(any(), anyString(), any(), eq("SOLID"), eq(0), any()))
                .thenThrow(new KnowledgeMediaDownloadException("not available", 404));

        listener.onMessage(event("BOT", false, "SOLID"));

        verify(zaloService).sendOutboundText(any(), eq("zalo-user"), eq("SOLID"), eq(0), any());
        verify(statusNotifier).failed("m1");
        verify(statusNotifier, never()).delivered("m1");
    }

    @Test
    void zaloDoesNotRepeatCaptionWhenUploadOutcomeIsUnknown() {
        var listener = zaloKnowledgeListener();
        when(zaloService.sendOutboundAttachments(any(), anyString(), any(), eq("SOLID"), eq(0), any()))
                .thenThrow(new ZaloBotApiException("request timed out", (Integer) null));

        listener.onMessage(event("BOT", false, "SOLID"));

        verify(zaloService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any());
        verify(statusNotifier).failed("m1");
    }

    @Test
    void guiTinNhanCuaAgentRaTelegram() {
        stubTelegramConversation();

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(telegramService).sendOutboundText(any(TenantChannel.class), eq("555"), eq("Chào bạn"), anyInt(), any(), any());
    }

    @Test
    void guiTinNhanCuaAiRaTelegram() {
        stubTelegramConversation();

        listener().onMessage(event("BOT", false, "Câu trả lời của AI"));

        verify(telegramService).sendOutboundText(
                any(TenantChannel.class), eq("555"), eq("Câu trả lời của AI"), anyInt(), any(), any());
        verify(deliveryTracker).markSent(eq("m1"), kenhDich(), eq("555"));
        verify(statusNotifier).delivered("m1");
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
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
    }

    @Test
    void boQuaGhiChuNoiBoDeKhongLoRaKhachHang() {
        listener().onMessage(event("AGENT", true, "khách này khó tính"));

        verifyNoInteractions(conversationClient);
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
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
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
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
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
    }

    @Test
    void kenhTelegramDaBiXoa_thiGhiNhanVaBaoAgent() {
        stubConversation(conversation("TELEGRAM", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.empty());

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(deliveryTracker).markSkipped(eq("m1"), contains("Không tìm thấy kênh"));
        verify(statusNotifier).failed("m1");
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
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

        listenerWithTextOnlyTelegram().onMessage(eventWithAttachments("", 1));

        verify(deliveryTracker).markSkipped("m1", "Chưa hỗ trợ gửi file đính kèm ra Telegram");
    }

    @Test
    void conversationDaXoa_thiBoQuaKhongGhiNhan() {
        when(conversationClient.getConversationById(CONVERSATION_ID)).thenThrow(feignError(400));

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(deliveryTracker, never()).claimOutbound(anyString(), any());
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
    }

    @Test
    void boQuaKhiKenhThuocTenantKhacVoiConversation() {
        stubConversation(conversation("TELEGRAM", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID))
                .thenReturn(Optional.of(telegramChannel("tenant-khac", true)));

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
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
    void kenhKhongHoTroFile_tinChiCoFile_thiBaoAgentKhongGuiDuoc() {
        stubTelegramConversation();

        listenerWithTextOnlyTelegram().onMessage(eventWithAttachments("", 1));

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
        verify(deliveryTracker).markSkipped(eq("m1"), contains("file"));
        verify(statusNotifier).failed("m1");
    }

    @Test
    void kenhKhongHoTroFile_tinCoCaChuVaFile_thiVanGuiPhanChu() {
        stubTelegramConversation();

        listenerWithTextOnlyTelegram().onMessage(eventWithAttachments("Xem file giúp mình", 2));

        verify(telegramService).sendOutboundText(any(TenantChannel.class), eq("555"), eq("Xem file giúp mình"), anyInt(), any(), any());
        verify(statusNotifier).delivered("m1");
    }

    @Test
    void telegramTinChiCoFile_thiGuiFileVaLuuIdTinCuaFile() {
        stubTelegramConversation();
        when(telegramService.sendOutboundAttachments(any(), anyString(), any(), anyInt(), any()))
                .thenReturn("555:200");

        listener().onMessage(eventWithAttachmentList(""));

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
        verify(telegramService).sendOutboundAttachments(kenhDich(), eq("555"),
                argThat(list -> list != null && list.size() == 1
                        && "https://bucket.s3.amazonaws.com/a.pdf".equals(list.get(0).getFileUrl())),
                eq(0), any());
        verify(messageClient).updateChannelMessageId("m1",
                Map.of("channel_message_id", "telegram:" + CHANNEL_ID + ":555:200"));
        verify(statusNotifier).delivered("m1");
    }

    @Test
    void telegramTinCoChuVaFile_thiGuiChuTruocRoiFile() {
        stubTelegramConversation();
        when(telegramService.sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any()))
                .thenReturn("555:100");
        when(telegramService.sendOutboundAttachments(any(), anyString(), any(), anyInt(), any()))
                .thenReturn("555:101");

        listener().onMessage(eventWithAttachmentList("Gửi bạn hợp đồng"));

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(telegramService);
        order.verify(telegramService).sendOutboundText(kenhDich(), eq("555"), eq("Gửi bạn hợp đồng"), anyInt(),
                any(), any());
        order.verify(telegramService).sendOutboundAttachments(kenhDich(), eq("555"), any(), eq(0), any());
        verify(messageClient).updateChannelMessageId("m1",
                Map.of("channel_message_id", "telegram:" + CHANNEL_ID + ":555:100"));
    }

    @Test
    void kenhHoTroCaption_thiGopChuVaoTepThanhMotTin() {
        stubTelegramConversation();
        when(deliveryTracker.claimOutbound(anyString(), any())).thenReturn(true);
        when(knowledgeMediaService.outboundAttachments(any())).thenReturn(List.of());
        java.util.List<String> captions = new java.util.ArrayList<>();
        ChatChannelSender captionSender = new ChatChannelSender() {
            @Override
            public ChannelType type() {
                return ChannelType.TELEGRAM;
            }

            @Override
            public String displayName() {
                return "Caption";
            }

            @Override
            public String sendText(TenantChannel channel, String recipientExternalId, String text,
                    int alreadySentParts, java.util.function.IntConsumer onPartSent) {
                throw new AssertionError("Không được gửi chữ thành tin riêng");
            }

            @Override
            public boolean supportsAttachments() {
                return true;
            }

            @Override
            public boolean supportsCaption(String text, List<iuh.fit.channelservice.dto.event.MessageAttachmentEvent> attachments) {
                return true;
            }

            @Override
            public String sendAttachmentsWithCaption(TenantChannel channel, String recipientExternalId,
                    List<iuh.fit.channelservice.dto.event.MessageAttachmentEvent> attachments, String caption,
                    int alreadySentAttachments, java.util.function.IntConsumer onAttachmentSent) {
                captions.add(caption);
                return "z-1";
            }
        };
        OutboundMessageListener listener = new OutboundMessageListener(objectMapper, conversationClient,
                contactClient, tenantChannelRepository, bindingRepository,
                new ChatChannelSenders(List.of(captionSender)), deliveryTracker, statusNotifier, messageClient,
                facebookService, new ReactionSyncService(messageClient), knowledgeMediaService,
                campaignDeliveryReporter, privateChatAttachments);

        listener.onMessage(eventWithAttachmentList("Gửi bạn hợp đồng"));

        assertThat(captions).containsExactly("Gửi bạn hợp đồng");
        verify(deliveryTracker).markSent(eq("m1"), any(), eq("555"));
    }

    @Test
    void lanGiaoLai_guiTiepTuPhanChuaGui() {
        stubTelegramConversation();
        when(deliveryTracker.sentParts("m1")).thenReturn(1);

        listener().onMessage(event("AGENT", false, "Tin dai"));

        verify(telegramService).sendOutboundText(any(TenantChannel.class), eq("555"), eq("Tin dai"), eq(1), any(), any());
    }

    @Test
    void instanceKhacDaNhanViec_thiKhongGuiLanHai() {
        stubTelegramConversation();
        when(deliveryTracker.claimOutbound(anyString(), any())).thenReturn(false);

        newListener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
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
                .when(telegramService).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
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
                .when(telegramService).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(deliveryTracker).markSkipped(eq("m1"), contains("blocked"));
        verify(statusNotifier).failed("m1");
        verify(deliveryTracker, never()).markFailed(anyString(), any(), any(), anyString());
    }

    @Test
    void tinChienDich_khachChanBot_thiBaoChienDichGuiThatBai() {
        stubTelegramConversation();
        doThrow(new TelegramApiException("Telegram từ chối yêu cầu sendMessage: Forbidden: bot was blocked by the user", 403))
                .when(telegramService).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());

        listener().onMessage(campaignEvent("Ưu đãi"));

        verify(campaignDeliveryReporter).failed(tuChienDich(), eq(CampaignFailureCode.BOT_BLOCKED), contains("blocked"));
        verify(statusNotifier).failed("m1");
    }

    @Test
    void tinChienDich_contactKhongCoDinhDanh_thiBaoChienDichGuiThatBai() {
        stubTelegramConversation();
        when(contactClient.getContactChannels(CONTACT_ID, TENANT_ID)).thenReturn(List.of());

        listener().onMessage(campaignEvent("Ưu đãi"));

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
        verify(campaignDeliveryReporter).failed(tuChienDich(), eq(CampaignFailureCode.NO_CHANNEL_IDENTITY), contains("định danh"));
    }

    @Test
    void tinChienDich_guiThanhCong_thiKhongBaoThatBai() {
        stubTelegramConversation();

        listener().onMessage(campaignEvent("Ưu đãi"));

        verify(telegramService).sendOutboundText(any(TenantChannel.class), eq("555"), eq("Ưu đãi"), anyInt(), any(), any());
        verify(campaignDeliveryReporter, never()).failed(any(), any(), any());
    }

    @Test
    void telegramBaoQuaTai_thiThuLai() {
        stubTelegramConversation();
        doThrow(new TelegramApiException("Telegram từ chối yêu cầu sendMessage: Too Many Requests", 429, 5))
                .when(telegramService).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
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

        verify(telegramService).sendOutboundText(any(TenantChannel.class), eq("777"), eq("Chào bạn"), anyInt(), any(), any());
        verifyNoInteractions(contactClient);
    }

    @Test
    void khongCoBindingVaContactCoHaiDinhDanhTelegram_thiKhongGui() {
        stubTelegramConversation();
        when(contactClient.getContactChannels(CONTACT_ID, TENANT_ID)).thenReturn(List.of(
                ContactChannelResponse.builder().channelType("TELEGRAM").externalUserId("555").build(),
                ContactChannelResponse.builder().channelType("TELEGRAM").externalUserId("666").build()));

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
        verify(deliveryTracker).markSkipped(eq("m1"), contains("nhiều định danh"));
        verify(statusNotifier).failed("m1");
    }

    @Test
    void khongCoBindingVaContactCoMotDinhDanh_thiGuiVaGhiBinding() {
        stubTelegramConversation();

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(bindingRepository).upsert(CONVERSATION_ID, CHANNEL_ID, "555", "555");
        verify(telegramService).sendOutboundText(any(TenantChannel.class), eq("555"), eq("Chào bạn"), anyInt(), any(), any());
    }

    @Test
    void bindingTroSangKenhKhacVoiConversation_thiKhongGui() {
        stubTelegramConversation();
        when(bindingRepository.findWithChannel(CONVERSATION_ID))
                .thenReturn(Optional.of(binding("kenh-khac", "777")));

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
        verify(deliveryTracker).markSkipped(eq("m1"), anyString());
    }

    private TenantChannel facebookChannel(boolean active) {
        return TenantChannel.builder()
                .id(CHANNEL_ID)
                .tenantId(TENANT_ID)
                .channelType(ChannelType.FB_MESSENGER)
                .isActive(active)
                .build();
    }

    private void stubFacebookConversation(boolean active) {
        stubConversation(conversation("FB_MESSENGER", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(facebookChannel(active)));
        when(contactClient.getContactChannels(CONTACT_ID, TENANT_ID)).thenReturn(List.of(
                ContactChannelResponse.builder().channelType("FB_MESSENGER").externalUserId("psid-1").build()));
    }

    private String privateAttachmentEvent(String tenant) {
        return """
                {"messageId":"m1","conversationId":"%s","tenantId":"%s","content":"[Image]",
                 "senderType":"AGENT","isInternal":false,
                 "attachments":[{"id":"att-1","storage_key":"chat/attachments/v2/tenant-1/image.png","mime_type":"image/png"}]}
                """.formatted(CONVERSATION_ID, tenant);
    }

    @Test
    void privateMessengerAttachmentIsVerifiedBeforeDeliveryAndSignedOnDemand() {
        stubFacebookConversation(true);
        var listener = listener();
        org.mockito.Mockito.doAnswer(call -> {
                    List<MessageAttachmentEvent> files = call.getArgument(4);
                    java.util.function.Function<MessageAttachmentEvent, String> sign = call.getArgument(6);
                    assertThat(sign.apply(files.get(0))).isEqualTo("https://storage.example/image");
                    java.util.function.BiConsumer<Integer, String> onPartSent = call.getArgument(7);
                    onPartSent.accept(1, "mid-private");
                    return null;
                }).when(facebookService).sendPrivateOutbound(any(), eq("psid-1"), isNull(), isNull(),
                        any(), eq(0), any(), any());
        when(privateChatAttachments.sign(eq(TENANT_ID), any())).thenReturn("https://storage.example/image");

        listener.onMessage(privateAttachmentEvent(TENANT_ID));

        var order = org.mockito.Mockito.inOrder(privateChatAttachments, facebookService, deliveryTracker);
        order.verify(privateChatAttachments).verify(eq(TENANT_ID), eq(CONVERSATION_ID), eq("m1"), any());
        order.verify(facebookService).sendPrivateOutbound(any(), eq("psid-1"), isNull(), isNull(),
                any(), eq(0), any(), any());
        order.verify(privateChatAttachments).sign(eq(TENANT_ID), any());
        order.verify(privateChatAttachments).rememberPrivatePart(TENANT_ID, CONVERSATION_ID, "m1",
                "facebook:" + CHANNEL_ID + ":mid-private");
        order.verify(deliveryTracker).markPartSent("m1", 1);
        verify(messageClient, never()).updateChannelMessageId(any(), any());
        verify(statusNotifier).delivered("m1");
    }

    @Test
    void privateTelegramFileIsVerifiedThenSentAsBytesWithoutSigningAUrl() {
        stubTelegramConversation();
        when(telegramService.sendOutboundAttachments(any(), anyString(), any(), anyInt(), any()))
                .thenReturn("555:300");

        listener().onMessage(privateAttachmentEvent(TENANT_ID));

        var order = org.mockito.Mockito.inOrder(privateChatAttachments, telegramService);
        order.verify(privateChatAttachments).verify(eq(TENANT_ID), eq(CONVERSATION_ID), eq("m1"), any());
        order.verify(telegramService).sendOutboundAttachments(kenhDich(), eq("555"),
                argThat(list -> list != null && list.size() == 1
                        && "chat/attachments/v2/tenant-1/image.png".equals(list.get(0).getStorageKey())),
                eq(0), any());
        verify(privateChatAttachments, never()).sign(any(), any());
        verify(statusNotifier).delivered("m1");
    }

    @Test
    void privateFileForChannelWithoutKeyReadsIsRejectedBeforeVerification() {
        stubTelegramConversation();
        listenerWithTextOnlyTelegram().onMessage(privateAttachmentEvent(TENANT_ID));

        verifyNoInteractions(privateChatAttachments);
        verify(telegramService, never()).sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any());
        verify(deliveryTracker).markSkipped(eq("m1"), anyString());
    }

    @Test
    void privateAttachmentFromWrongTenantNeverReachesSignerOrFacebook() {
        stubFacebookConversation(true);
        listener().onMessage(privateAttachmentEvent("wrong-tenant"));

        verifyNoInteractions(privateChatAttachments, facebookService);
        verify(deliveryTracker).markSkipped(eq("m1"), anyString());
    }

    @Test
    void privateInstagramImageStoresInstagramMIDBeforeMarkingProgress() {
        stubConversation(conversation("INSTAGRAM", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(TenantChannel.builder()
                .id(CHANNEL_ID).tenantId(TENANT_ID).channelType(ChannelType.INSTAGRAM).isActive(true).build()));
        when(contactClient.getContactChannels(CONTACT_ID, TENANT_ID)).thenReturn(List.of(
                ContactChannelResponse.builder().channelType("INSTAGRAM").externalUserId("igsid-1").build()));
        var listener = listener();
        when(privateChatAttachments.sign(eq(TENANT_ID), any())).thenReturn("https://storage.example/image");
        org.mockito.Mockito.doAnswer(call -> {
            List<MessageAttachmentEvent> attachments = call.getArgument(3);
            java.util.function.Function<MessageAttachmentEvent, String> sign = call.getArgument(5);
            java.util.function.BiConsumer<Integer, String> progress = call.getArgument(6);
            assertThat(sign.apply(attachments.get(0))).isEqualTo("https://storage.example/image");
            progress.accept(1, "ig-mid");
            return null;
        }).when(instagramService).sendPrivateOutbound(any(), eq("igsid-1"), isNull(), any(), eq(0), any(), any());

        listener.onMessage(privateAttachmentEvent(TENANT_ID));

        var order = org.mockito.Mockito.inOrder(privateChatAttachments, deliveryTracker, statusNotifier);
        order.verify(privateChatAttachments).verify(eq(TENANT_ID), eq(CONVERSATION_ID), eq("m1"), any());
        order.verify(privateChatAttachments).sign(eq(TENANT_ID), any());
        order.verify(privateChatAttachments).rememberPrivatePart(TENANT_ID, CONVERSATION_ID, "m1",
                "instagram:" + CHANNEL_ID + ":ig-mid");
        order.verify(deliveryTracker).markPartSent("m1", 1);
        order.verify(statusNotifier).delivered("m1");
        verifyNoInteractions(facebookService);
    }

    private String replyEvent(String content, String originalMessageId) {
        return """
                {"messageId":"m1","conversationId":"%s","tenantId":"%s","content":"%s",
                 "senderType":"AGENT","senderId":"agent-1","isInternal":false,
                 "reply":{"original_message_id":"%s"}}
                """.formatted(CONVERSATION_ID, TENANT_ID, content, originalMessageId);
    }

    private String reactionEvent(String senderType, String emoji, String action) {
        return """
                {"type":"message.reaction_changed","messageId":"target-1","conversationId":"%s",
                 "tenantId":"%s","userId":"agent-1","senderType":"%s","emoji":"%s","action":"%s"}
                """.formatted(CONVERSATION_ID, TENANT_ID, senderType, emoji, action);
    }

    private void stubOriginalMessage(String messageId, String channelMessageId) {
        when(messageClient.getMessageById(messageId))
                .thenReturn(Map.of("data", Map.of("id", messageId, "channel_message_id", channelMessageId)));
    }

    @Test
    void facebookReply_tachMidTuChannelMessageIdCuaTinGoc() {
        stubFacebookConversation(true);
        stubOriginalMessage("orig-1", "facebook:" + CHANNEL_ID + ":mid-orig");

        listener().onMessage(replyEvent("Chào bạn", "orig-1"));

        verify(facebookService).sendOutboundText(kenhDich(), eq("psid-1"), eq("Chào bạn"), anyInt(), any(),
                eq("mid-orig"));
    }

    @Test
    void facebookReply_tinGocThuocKenhKhac_thiKhongGanReply() {
        stubFacebookConversation(true);
        stubOriginalMessage("orig-1", "facebook:kenh-khac:mid-orig");

        listener().onMessage(replyEvent("Chào bạn", "orig-1"));

        verify(facebookService).sendOutboundText(kenhDich(), eq("psid-1"), eq("Chào bạn"), anyInt(), any(),
                isNull());
    }

    @Test
    void facebookGuiXong_thiLuuChannelMessageIdTheoDinhDangFacebook() {
        stubFacebookConversation(true);
        when(facebookService.sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any()))
                .thenReturn("mid-sent");

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(messageClient).updateChannelMessageId("m1",
                Map.of("channel_message_id", "facebook:" + CHANNEL_ID + ":mid-sent"));
    }

    @Test
    void facebookKhongTraId_thiKhongLuuChannelMessageId() {
        stubFacebookConversation(true);
        when(facebookService.sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any()))
                .thenReturn(null);

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(messageClient, never()).updateChannelMessageId(anyString(), any());
    }

    @Test
    void telegramGuiXong_thiLuuChannelMessageIdTheoDinhDangTelegram() {
        stubTelegramConversation();
        when(telegramService.sendOutboundText(any(), anyString(), anyString(), anyInt(), any(), any()))
                .thenReturn("555:100");

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(messageClient).updateChannelMessageId("m1",
                Map.of("channel_message_id", "telegram:" + CHANNEL_ID + ":555:100"));
    }

    @Test
    void telegramKhongTraId_thiKhongLuuChannelMessageId() {
        stubTelegramConversation();

        listener().onMessage(event("AGENT", false, "Chào bạn"));

        verify(messageClient, never()).updateChannelMessageId(anyString(), any());
    }

    @Test
    void telegramReply_tachMessageIdTuChannelMessageIdCuaTinGoc() {
        stubTelegramConversation();
        stubOriginalMessage("orig-1", "telegram:" + CHANNEL_ID + ":555:5");

        listener().onMessage(replyEvent("Chào bạn", "orig-1"));

        verify(telegramService).sendOutboundText(kenhDich(), eq("555"), eq("Chào bạn"), anyInt(), any(), eq(5L));
    }

    @Test
    void telegramReply_tinGocCuaKenhFacebook_thiKhongGanReply() {
        stubTelegramConversation();
        stubOriginalMessage("orig-1", "facebook:" + CHANNEL_ID + ":mid-orig");

        listener().onMessage(replyEvent("Chào bạn", "orig-1"));

        verify(telegramService).sendOutboundText(kenhDich(), eq("555"), eq("Chào bạn"), anyInt(), any(),
                isNull());
    }

    @Test
    void camXucCuaAgentTrenFacebook_thiGuiQuaFacebookService() {
        stubFacebookConversation(true);

        newListener().onMessage(reactionEvent("AGENT", "👍", "react"));

        verify(facebookService).sendOutboundReaction(kenhDich(), eq("psid-1"), eq("target-1"), eq("👍"),
                eq("react"));
    }

    @Test
    void goCamXucCuaAgentTrenFacebook_thiGuiUnreact() {
        stubFacebookConversation(true);

        newListener().onMessage(reactionEvent("AGENT", "👍", "unreact"));

        verify(facebookService).sendOutboundReaction(kenhDich(), eq("psid-1"), eq("target-1"), eq("👍"),
                eq("unreact"));
    }

    @Test
    void camXucTrenKenhFacebookDangTat_thiKhongGui() {
        stubFacebookConversation(false);

        newListener().onMessage(reactionEvent("AGENT", "👍", "react"));

        verify(facebookService, never()).sendOutboundReaction(any(), any(), any(), any(), any());
    }

    @Test
    void camXucCuaKhach_thiKhongGuiRaKenh() {
        stubFacebookConversation(true);

        newListener().onMessage(reactionEvent("CUSTOMER", "👍", "react"));

        verifyNoInteractions(conversationClient);
        verify(facebookService, never()).sendOutboundReaction(any(), any(), any(), any(), any());
    }

    private void stubTargetMessage(String channelMessageId, java.util.List<Map<String, Object>> reactions) {
        Map<String, Object> data = new java.util.HashMap<>();
        data.put("id", "target-1");
        if (channelMessageId != null) {
            data.put("channel_message_id", channelMessageId);
        }
        data.put("reactions", reactions);
        when(messageClient.getMessageById("target-1")).thenReturn(Map.of("data", data));
    }

    private Map<String, Object> reactionOf(String userId, String emoji, String createdAt) {
        return Map.of("user_id", userId, "emoji", emoji, "created_at", createdAt);
    }

    @Test
    void camXucCuaAgentTrenTelegram_thiDongBoTheoTrangThai() {
        stubTelegramConversation();
        stubTargetMessage("telegram:" + CHANNEL_ID + ":555:10",
                java.util.List.of(reactionOf("agent-1", "😂", "2026-10-11T01:00:00Z")));

        newListener().onMessage(reactionEvent("AGENT", "😂", "react"));

        verify(telegramService).sendOutboundReaction(kenhDich(), eq("555"), eq(10L), eq("🤣"));
        verify(facebookService, never()).sendOutboundReaction(any(), any(), any(), any(), any());
        verifyNoInteractions(statusNotifier);
    }

    @Test
    void telegramHaiAgent_goCuaB_thiGiuCamXucCuaA() {
        stubTelegramConversation();
        stubTargetMessage("telegram:" + CHANNEL_ID + ":555:10",
                java.util.List.of(reactionOf("agent-a", "❤️", "2026-10-11T01:00:00Z")));

        newListener().onMessage(reactionEvent("AGENT", "👍", "unreact"));

        verify(telegramService).sendOutboundReaction(kenhDich(), eq("555"), eq(10L), eq("❤"));
    }

    @Test
    void telegramSuKienToiSauKhiDaGoHet_thiGoTrenTelegram() {
        stubTelegramConversation();
        stubTargetMessage("telegram:" + CHANNEL_ID + ":555:10", java.util.List.of());

        newListener().onMessage(reactionEvent("AGENT", "👍", "react"));

        verify(telegramService).sendOutboundReaction(kenhDich(), eq("555"), eq(10L), isNull());
    }

    @Test
    void telegramChonCamXucAgentMoiNhat_vaBoQuaCamXucCuaKhach() {
        stubTelegramConversation();
        stubTargetMessage("telegram:" + CHANNEL_ID + ":555:10", java.util.List.of(
                reactionOf("agent-a", "👍", "2026-10-11T01:00:00Z"),
                reactionOf(CONTACT_ID, "🔥", "2026-10-11T03:00:00Z"),
                reactionOf("agent-b", "😢", "2026-10-11T02:00:00Z")));

        newListener().onMessage(reactionEvent("AGENT", "😢", "react"));

        verify(telegramService).sendOutboundReaction(kenhDich(), eq("555"), eq(10L), eq("😢"));
    }

    @Test
    void telegramTinChuaCoIdTrenTelegram_thiKhongGoiApi() {
        stubTelegramConversation();
        stubTargetMessage(null, java.util.List.of(reactionOf("agent-1", "👍", "2026-10-11T01:00:00Z")));

        newListener().onMessage(reactionEvent("AGENT", "👍", "react"));

        verify(telegramService, never()).sendOutboundReaction(any(), any(), any(), any());
    }

    @Test
    void telegramKhongTimDuocNguoiNhan_thiKhongDanhDauTinThatBai() {
        stubTelegramConversation();
        when(contactClient.getContactChannels(CONTACT_ID, TENANT_ID)).thenReturn(List.of());
        stubTargetMessage("telegram:" + CHANNEL_ID + ":555:10",
                java.util.List.of(reactionOf("agent-1", "👍", "2026-10-11T01:00:00Z")));

        newListener().onMessage(reactionEvent("AGENT", "👍", "react"));

        verify(telegramService, never()).sendOutboundReaction(any(), any(), any(), any());
        verify(deliveryTracker, never()).markSkipped(anyString(), anyString());
        verifyNoInteractions(statusNotifier);
    }

    @Test
    void telegramKenhTat_thiKhongDongBo() {
        stubConversation(conversation("TELEGRAM", CHANNEL_ID));
        when(tenantChannelRepository.findById(CHANNEL_ID)).thenReturn(Optional.of(telegramChannel(TENANT_ID, false)));

        newListener().onMessage(reactionEvent("AGENT", "👍", "react"));

        verify(telegramService, never()).sendOutboundReaction(any(), any(), any(), any());
        verify(messageClient, never()).getMessageById(anyString());
    }

    @Test
    void telegramLoiTamThoi_thiNemDeThuLai() {
        stubTelegramConversation();
        stubTargetMessage("telegram:" + CHANNEL_ID + ":555:10",
                java.util.List.of(reactionOf("agent-1", "👍", "2026-10-11T01:00:00Z")));
        doThrow(new TelegramApiException("Too Many Requests", 429, 3))
                .when(telegramService).sendOutboundReaction(any(), any(), any(), any());
        OutboundMessageListener listener = newListener();
        String payload = reactionEvent("AGENT", "👍", "react");

        assertThatThrownBy(() -> listener.onMessage(payload)).isInstanceOf(TelegramApiException.class);
    }

    @Test
    void telegramLoiVinhVien_thiBoQuaKhongNem() {
        stubTelegramConversation();
        stubTargetMessage("telegram:" + CHANNEL_ID + ":555:10",
                java.util.List.of(reactionOf("agent-1", "👍", "2026-10-11T01:00:00Z")));
        doThrow(new TelegramApiException("Bad Request: REACTION_INVALID", 400))
                .when(telegramService).sendOutboundReaction(any(), any(), any(), any());

        newListener().onMessage(reactionEvent("AGENT", "👍", "react"));

        verify(telegramService).sendOutboundReaction(any(), any(), any(), any());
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
