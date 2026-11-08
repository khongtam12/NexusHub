package iuh.fit.channelservice.inbound;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.dto.chat.AttachmentKind;
import iuh.fit.channelservice.dto.chat.ChatParticipant;
import iuh.fit.channelservice.dto.chat.InboundAttachment;
import iuh.fit.channelservice.dto.chat.InboundChatMessage;
import iuh.fit.channelservice.dto.chat.InboundReaction;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.chat.MediaStorageRequest;
import iuh.fit.channelservice.dto.chat.StoredMedia;
import iuh.fit.channelservice.dto.event.InboundReactionChangedEvent;
import iuh.fit.channelservice.dto.request.CreateGuestContactRequest;
import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import iuh.fit.channelservice.exception.MediaTooLargeException;
import iuh.fit.channelservice.exception.MediaTransferException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelConversationBindingRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.service.ChannelDeliveryTracker;
import iuh.fit.channelservice.service.ChannelMediaStorage;
import iuh.fit.channelservice.service.InboundMessageOutboxService;
import iuh.fit.channelservice.service.InboundOutboxFeatureFlags;
import iuh.fit.channelservice.service.MediaSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.HashMap;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ChatInboundPipelineTest {

    private static final String CHANNEL_ID = "channel-1";
    private static final String TENANT_ID = "tenant-1";
    private static final Instant SENT_AT = Instant.parse("2026-11-08T02:54:36Z");

    @Mock
    private ContactClient contactClient;
    @Mock
    private ConversationClient conversationClient;
    @Mock
    private MessageClient messageClient;
    @Mock
    private ChannelDeliveryTracker deliveryTracker;
    @Mock
    private ChannelConversationBindingRepository bindingRepository;
    @Mock
    private TenantChannelRepository tenantChannelRepository;
    @Mock
    private ChannelMediaStorage mediaStorage;
    @Mock
    private InboundMessageOutboxService outboxService;
    @Mock
    private InboundOutboxFeatureFlags outboxFlags;

    private ChatInboundPipeline pipeline;

    @BeforeEach
    void setUp() {
        pipeline = new ChatInboundPipeline(contactClient, conversationClient, messageClient, deliveryTracker,
                bindingRepository, tenantChannelRepository, mediaStorage, outboxService, outboxFlags);
        when(deliveryTracker.claimInboundEvent(anyString(), any())).thenReturn(true);
        when(contactClient.getOrCreateGuestContact(any())).thenReturn("contact-1");
        when(conversationClient.getOrCreateActiveConversation(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("conv-1");
        when(messageClient.saveMessage(any())).thenReturn(Map.of("data", Map.of("id", "msg-1")));
    }

    private TenantChannel channel(Map<String, Object> config) {
        return TenantChannel.builder()
                .id(CHANNEL_ID)
                .tenantId(TENANT_ID)
                .channelType(ChannelType.TELEGRAM)
                .isActive(true)
                .config(config)
                .build();
    }

    private ChatParticipant participant() {
        return ChatParticipant.builder()
                .externalUserId("555")
                .guestId("555")
                .displayName("Lan")
                .contactAttributes(Map.of("telegramUserId", "555"))
                .build();
    }

    private InboundChatMessage.InboundChatMessageBuilder message() {
        return InboundChatMessage.builder()
                .channel(channel(new HashMap<>()))
                .platformKey("telegram")
                .externalEventId("42")
                .participant(participant())
                .externalChatId("777")
                .platformRef("777:10")
                .sentAt(SENT_AT)
                .fallbackContent("[Image]");
    }

    private SaveMessageRequest savedRequest() {
        ArgumentCaptor<SaveMessageRequest> captor = ArgumentCaptor.forClass(SaveMessageRequest.class);
        verify(messageClient).saveMessage(captor.capture());
        return captor.getValue();
    }

    private InboundAttachment persistedPhoto(MediaSource source) {
        return InboundAttachment.builder()
                .kind(AttachmentKind.IMAGE)
                .fileName("photo.jpg")
                .mimeType("image/jpeg")
                .sizeHint(1234L)
                .source(source)
                .persist(true)
                .build();
    }

    @Test
    void tinChu_luuDungContactConversationBindingVaMessage() {
        String messageId = pipeline.accept(message().text("chào shop")
                .payload(Map.of("source", "telegram")).build());

        assertThat(messageId).isEqualTo("msg-1");
        ArgumentCaptor<CreateGuestContactRequest> contact = ArgumentCaptor.forClass(CreateGuestContactRequest.class);
        verify(contactClient).getOrCreateGuestContact(contact.capture());
        assertThat(contact.getValue().getGuestId()).isEqualTo("555");
        assertThat(contact.getValue().getChannelType()).isEqualTo("TELEGRAM");
        assertThat(contact.getValue().getCustomAttributes()).containsEntry("telegramUserId", "555");
        verify(conversationClient).getOrCreateActiveConversation("contact-1", "TELEGRAM", TENANT_ID, CHANNEL_ID);
        verify(bindingRepository).upsert("conv-1", CHANNEL_ID, "777", "555");

        SaveMessageRequest saved = savedRequest();
        assertThat(saved.getConversationId()).isEqualTo("conv-1");
        assertThat(saved.getSenderId()).isEqualTo("contact-1");
        assertThat(saved.getSenderName()).isEqualTo("Lan");
        assertThat(saved.getSenderType()).isEqualTo("CUSTOMER");
        assertThat(saved.getDirection()).isEqualTo("INBOUND");
        assertThat(saved.getMessageType()).isEqualTo("TEXT");
        assertThat(saved.getContent()).isEqualTo("chào shop");
        assertThat(saved.getChannelMessageId()).isEqualTo("telegram:channel-1:777:10");
        assertThat(saved.getSentAt()).isEqualTo(SENT_AT);
        assertThat(saved.getPayload()).containsEntry("source", "telegram");
        assertThat(saved.getAttachments()).isNull();
        assertThat(saved.getReply()).isNull();
    }

    @Test
    void messageServiceTraIdOCapNgoai_vanLayDuoc() {
        when(messageClient.saveMessage(any())).thenReturn(Map.of("id", "msg-2"));

        assertThat(pipeline.accept(message().text("hi").build())).isEqualTo("msg-2");
    }

    @Test
    void khongCoText_thiDungNoiDungDuPhong() {
        pipeline.accept(message().text(" ").build());

        assertThat(savedRequest().getContent()).isEqualTo("[Image]");
    }

    @Test
    void khongCoPlatformRef_thiKhongCoChannelMessageId() {
        pipeline.accept(message().platformRef(null).text("hi").build());

        assertThat(savedRequest().getChannelMessageId()).isNull();
    }

    @Test
    void khongCoChatId_thiBindingTheoUserId() {
        pipeline.accept(message().externalChatId(null).text("hi").build());

        verify(bindingRepository).upsert("conv-1", CHANNEL_ID, "555", "555");
    }

    @Test
    void suKienTrung_thiKhongGoiGi() {
        when(deliveryTracker.claimInboundEvent(CHANNEL_ID, "42")).thenReturn(false);

        assertThat(pipeline.accept(message().text("hi").build())).isNull();

        verifyNoInteractions(contactClient, conversationClient, messageClient, bindingRepository);
    }

    @Test
    void loiGiuaChung_thiTraLaiQuyenXuLyVaNemLai() {
        when(conversationClient.getOrCreateActiveConversation(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new IllegalStateException("conversation-service down"));
        InboundChatMessage inbound = message().text("hi").build();

        assertThatThrownBy(() -> pipeline.accept(inbound)).isInstanceOf(IllegalStateException.class);

        verify(deliveryTracker).releaseInboundEvent(CHANNEL_ID, "42");
    }

    @Test
    void thanhCong_thiKhongTraLaiQuyenXuLy() {
        pipeline.accept(message().text("hi").build());

        verify(deliveryTracker, never()).releaseInboundEvent(anyString(), any());
    }

    @Test
    void kenhCoLoiCu_thiXoaLoi() {
        Map<String, Object> config = new HashMap<>();
        config.put("lastInboundError", "boom");

        pipeline.accept(message().channel(channel(config)).text("hi").build());

        verify(tenantChannelRepository).clearInboundError(CHANNEL_ID);
    }

    @Test
    void kenhKhongCoLoiCu_thiKhongGhiKenh() {
        pipeline.accept(message().text("hi").build());

        verify(tenantChannelRepository, never()).clearInboundError(anyString());
    }

    @Test
    void media_luuThanhCong_thiGanThongTinStorage() {
        MediaSource source = max -> new MediaContent(new byte[] {1}, "image/jpeg");
        when(mediaStorage.store(eq(source), any())).thenReturn(
                new StoredMedia("https://bucket.s3.amazonaws.com/a.jpg", "telegram/k.jpg", "image/jpeg", 99));

        pipeline.accept(message().attachments(List.of(persistedPhoto(source))).build());

        ArgumentCaptor<MediaStorageRequest> request = ArgumentCaptor.forClass(MediaStorageRequest.class);
        verify(mediaStorage).store(eq(source), request.capture());
        assertThat(request.getValue()).isEqualTo(new MediaStorageRequest("telegram", TENANT_ID, CHANNEL_ID,
                "777:10", "photo.jpg", "image/jpeg"));

        SaveMessageRequest saved = savedRequest();
        assertThat(saved.getMessageType()).isEqualTo("MEDIA");
        assertThat(saved.getContent()).isEqualTo("[Image]");
        assertThat(saved.getAttachments()).hasSize(1);
        assertThat(saved.getAttachments().get(0))
                .containsEntry("id", "telegram:777:10:0")
                .containsEntry("file_name", "photo.jpg")
                .containsEntry("file_url", "https://bucket.s3.amazonaws.com/a.jpg")
                .containsEntry("storage_key", "telegram/k.jpg")
                .containsEntry("mime_type", "image/jpeg")
                .containsEntry("file_size_byte", 99L)
                .containsEntry("attachment_kind", "image")
                .containsEntry("disposition", "attachment")
                .containsEntry("inline", false)
                .containsEntry("upload_status", "READY");
    }

    @Test
    void media_luuLoi_thiDanhDauFailedVaVanLuuTin() {
        MediaSource source = max -> new MediaContent(new byte[] {1}, "image/jpeg");
        when(mediaStorage.store(eq(source), any()))
                .thenThrow(new MediaTransferException("Object storage upload returned HTTP 500", 500));

        pipeline.accept(message().attachments(List.of(persistedPhoto(source))).build());

        Map<String, Object> attachment = savedRequest().getAttachments().get(0);
        assertThat(attachment)
                .containsEntry("upload_status", "FAILED")
                .containsEntry("upload_error", "Không thể lưu tệp đính kèm.")
                .containsEntry("file_url", "");
        verify(deliveryTracker, never()).releaseInboundEvent(anyString(), any());
    }

    @Test
    void media_quaLon_thiBaoGioiHanTheoMb() {
        MediaSource source = max -> {
            throw new MediaTooLargeException(20L * 1024 * 1024);
        };
        when(mediaStorage.store(eq(source), any())).thenAnswer(invocation -> source.open(0));

        pipeline.accept(message().attachments(List.of(persistedPhoto(source))).build());

        assertThat(savedRequest().getAttachments().get(0))
                .containsEntry("upload_status", "FAILED")
                .containsEntry("upload_error", "Tệp vượt quá 20MB nên không tải về được.");
    }

    @Test
    void media_khongCanLuu_thiGiuUrlHienThiVaTruongRieng() {
        InboundAttachment sticker = InboundAttachment.builder()
                .kind(AttachmentKind.STICKER)
                .fileName("sticker")
                .mimeType("image/webp")
                .persist(false)
                .displayUrl("https://cdn.example.org/s.webp")
                .extraFields(Map.of("content_id", "sticker-1"))
                .build();

        pipeline.accept(message().attachments(List.of(sticker)).build());

        verifyNoInteractions(mediaStorage);
        assertThat(savedRequest().getAttachments().get(0))
                .containsEntry("file_url", "https://cdn.example.org/s.webp")
                .containsEntry("attachment_kind", "sticker")
                .containsEntry("content_id", "sticker-1")
                .doesNotContainKey("upload_status");
    }

    @Test
    void reply_timThayTinGoc_thiGanReply() {
        when(messageClient.getMessageByChannelMessageId(TENANT_ID, "telegram:channel-1:777:5"))
                .thenReturn(Map.of("data", Map.of("id", "orig-1", "sender_id", "agent-1", "sender_name", "Agent",
                        "message_type", "TEXT", "content", "xin chào")));

        pipeline.accept(message().text("ok").replyToPlatformRef("777:5").build());

        assertThat(savedRequest().getReply())
                .containsEntry("original_message_id", "orig-1")
                .containsEntry("sender_id", "agent-1")
                .containsEntry("sender_name", "Agent")
                .containsEntry("message_type", "TEXT")
                .containsEntry("content", "xin chào")
                .containsEntry("attachments", List.of());
    }

    @Test
    void reply_khongTimThayTinGoc_thiBoReplyVanLuuTin() {
        when(messageClient.getMessageByChannelMessageId(anyString(), anyString()))
                .thenThrow(new IllegalStateException("not found"));

        pipeline.accept(message().text("ok").replyToPlatformRef("777:5").build());

        assertThat(savedRequest().getReply()).isNull();
    }

    private InboundReaction.InboundReactionBuilder reaction() {
        return InboundReaction.builder()
                .channel(channel(new HashMap<>()))
                .platformKey("telegram")
                .externalEventId("43")
                .participant(participant())
                .targetPlatformRef("777:10");
    }

    @SuppressWarnings("unchecked")
    @Test
    void camXuc_doiEmoji_thiChiGuiReactEmojiMoi() {
        when(messageClient.getMessageByChannelMessageId(TENANT_ID, "telegram:channel-1:777:10"))
                .thenReturn(Map.of("data", Map.of("id", "msg-9")));

        pipeline.accept(reaction().removed(List.of("👍")).added(List.of("❤")).build());

        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(messageClient).setReaction(eq("msg-9"), body.capture());
        assertThat(body.getValue())
                .containsEntry("emoji", "❤")
                .containsEntry("action", "react")
                .containsEntry("user_id", "contact-1")
                .containsEntry("user_name", "Lan");
    }

    @SuppressWarnings("unchecked")
    @Test
    void camXuc_chiGo_thiGuiUnreact() {
        when(messageClient.getMessageByChannelMessageId(TENANT_ID, "telegram:channel-1:777:10"))
                .thenReturn(Map.of("data", Map.of("id", "msg-9")));

        pipeline.accept(reaction().removed(List.of("👍")).build());

        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(messageClient).setReaction(eq("msg-9"), body.capture());
        assertThat(body.getValue()).containsEntry("emoji", "👍").containsEntry("action", "unreact");
    }

    @Test
    void camXuc_khongDoiGi_thiBoQua() {
        pipeline.accept(reaction().build());

        verifyNoInteractions(messageClient, contactClient, outboxService);
    }

    @Test
    void outbox_tinNhan_ghiOutboxThayVaGoiMessageService() {
        when(outboxFlags.isEnabledFor(ChannelType.TELEGRAM)).thenReturn(true);
        when(outboxService.enqueue(eq("TELEGRAM"), eq(CHANNEL_ID), eq("telegram:channel-1:777:10"), any()))
                .thenReturn(true);
        when(messageClient.getMessageByChannelMessageId(TENANT_ID, "telegram:channel-1:777:5"))
                .thenReturn(Map.of("data", Map.of("id", "orig-1")));

        String id = pipeline.accept(message().text("hi").replyToPlatformRef("777:5").build());

        assertThat(id).isEqualTo("telegram:channel-1:777:10");
        ArgumentCaptor<SaveMessageRequest> request = ArgumentCaptor.forClass(SaveMessageRequest.class);
        verify(outboxService).enqueue(eq("TELEGRAM"), eq(CHANNEL_ID), eq("telegram:channel-1:777:10"),
                request.capture());
        assertThat(request.getValue().getChannelMessageId()).isEqualTo("telegram:channel-1:777:10");
        assertThat(request.getValue().getReply()).containsEntry("original_message_id", "orig-1");
        assertThat(request.getValue().getPayload()).isNull();
        verify(messageClient, never()).saveMessage(any());
        verify(deliveryTracker, never()).claimInboundEvent(anyString(), any());
    }

    @Test
    void outbox_replyKhongTimThayTinGoc_thiVanGhiOutboxKhongCoTrichDan() {
        when(outboxFlags.isEnabledFor(ChannelType.TELEGRAM)).thenReturn(true);
        when(outboxService.enqueue(anyString(), anyString(), anyString(), any())).thenReturn(true);
        when(messageClient.getMessageByChannelMessageId(anyString(), anyString()))
                .thenThrow(new IllegalStateException("message-service down"));

        String id = pipeline.accept(message().text("hi").replyToPlatformRef("777:5").build());

        assertThat(id).isEqualTo("telegram:channel-1:777:10");
        ArgumentCaptor<SaveMessageRequest> request = ArgumentCaptor.forClass(SaveMessageRequest.class);
        verify(outboxService).enqueue(anyString(), anyString(), anyString(), request.capture());
        assertThat(request.getValue().getReply()).isNull();
        assertThat(request.getValue().getPayload()).isNull();
    }

    @Test
    void outbox_tinTrung_thiTraNull() {
        when(outboxFlags.isEnabledFor(ChannelType.TELEGRAM)).thenReturn(true);
        when(outboxService.enqueue(anyString(), anyString(), anyString(), any())).thenReturn(false);

        assertThat(pipeline.accept(message().text("hi").build())).isNull();
    }

    @Test
    void outbox_loi_thiKhongTraLaiQuyenXuLyVaNemLai() {
        when(outboxFlags.isEnabledFor(ChannelType.TELEGRAM)).thenReturn(true);
        when(outboxService.enqueue(anyString(), anyString(), anyString(), any()))
                .thenThrow(new IllegalStateException("db down"));
        InboundChatMessage inbound = message().text("hi").build();

        assertThatThrownBy(() -> pipeline.accept(inbound)).isInstanceOf(IllegalStateException.class);

        verify(deliveryTracker, never()).releaseInboundEvent(anyString(), any());
    }

    @Test
    void outbox_khongCoPlatformRef_thiKhoaTheoEventId() {
        when(outboxFlags.isEnabledFor(ChannelType.TELEGRAM)).thenReturn(true);
        when(outboxService.enqueue(anyString(), anyString(), anyString(), any())).thenReturn(true);

        pipeline.accept(message().platformRef(null).text("hi").build());

        verify(outboxService).enqueue(eq("TELEGRAM"), eq(CHANNEL_ID), eq("telegram:channel-1:event:42"), any());
    }

    @Test
    void outbox_camXuc_ghiOutboxKhongTraTinGoc() {
        when(outboxFlags.isEnabledFor(ChannelType.TELEGRAM)).thenReturn(true);

        pipeline.accept(reaction().removed(List.of("👍")).added(List.of("❤")).build());

        ArgumentCaptor<InboundReactionChangedEvent> event = ArgumentCaptor.forClass(InboundReactionChangedEvent.class);
        verify(outboxService).enqueueReaction(eq("TELEGRAM"), eq(CHANNEL_ID), eq("telegram:channel-1:reaction:43"),
                event.capture());
        assertThat(event.getValue().getTenantId()).isEqualTo(TENANT_ID);
        assertThat(event.getValue().getTargetChannelMessageId()).isEqualTo("telegram:channel-1:777:10");
        assertThat(event.getValue().getUserId()).isEqualTo("contact-1");
        assertThat(event.getValue().getUserName()).isEqualTo("Lan");
        assertThat(event.getValue().getEmoji()).isEqualTo("❤");
        assertThat(event.getValue().getAction()).isEqualTo("react");
        verify(messageClient, never()).getMessageByChannelMessageId(anyString(), anyString());
        verify(messageClient, never()).setReaction(anyString(), any());
        verify(deliveryTracker, never()).claimInboundEvent(anyString(), any());
    }

    @Test
    void camXuc_khongTimThayTinGoc_thiBoQua() {
        when(messageClient.getMessageByChannelMessageId(anyString(), anyString())).thenReturn(Map.of());

        pipeline.accept(reaction().added(List.of("👍")).build());

        verify(messageClient, never()).setReaction(anyString(), any());
        verifyNoInteractions(contactClient);
    }

    @Test
    void camXuc_suKienTrung_thiKhongGoiGi() {
        when(deliveryTracker.claimInboundEvent(CHANNEL_ID, "43")).thenReturn(false);

        pipeline.accept(reaction().added(List.of("👍")).build());

        verifyNoInteractions(messageClient, contactClient);
    }

    @Test
    void camXuc_loi_thiTraLaiQuyenXuLy() {
        when(messageClient.getMessageByChannelMessageId(anyString(), anyString()))
                .thenReturn(Map.of("data", Map.of("id", "msg-9")));
        when(contactClient.getOrCreateGuestContact(any())).thenThrow(new IllegalStateException("down"));
        InboundReaction inbound = reaction().added(List.of("👍")).build();

        assertThatThrownBy(() -> pipeline.accept(inbound)).isInstanceOf(IllegalStateException.class);

        verify(deliveryTracker).releaseInboundEvent(CHANNEL_ID, "43");
    }
}
