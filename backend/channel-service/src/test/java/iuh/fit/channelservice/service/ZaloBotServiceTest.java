package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ZaloBotApiClient;
import iuh.fit.channelservice.dto.chat.InboundChatMessage;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.dto.zalobot.ZaloBotChat;
import iuh.fit.channelservice.dto.zalobot.ZaloBotInfo;
import iuh.fit.channelservice.dto.zalobot.ZaloBotMessage;
import iuh.fit.channelservice.dto.zalobot.ZaloBotSentMessage;
import iuh.fit.channelservice.dto.zalobot.ZaloBotUpdate;
import iuh.fit.channelservice.dto.zalobot.ZaloBotUser;
import iuh.fit.channelservice.dto.zalobot.ZaloBotWebhookInfo;
import iuh.fit.channelservice.dto.zalobot.ZaloBotWebhookVerification;
import iuh.fit.channelservice.exception.InvalidWebhookSecretException;
import iuh.fit.channelservice.exception.MediaTransferException;
import iuh.fit.channelservice.inbound.ChatInboundPipeline;
import iuh.fit.channelservice.inbound.ZaloBotInboundAdapter;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ZaloBotServiceTest {

    private static final String TOKEN = "239144385876117864:test-token";

    private final TenantChannelRepository repository = mock(TenantChannelRepository.class);
    private final ZaloBotApiClient apiClient = mock(ZaloBotApiClient.class);
    private final ChatInboundPipeline pipeline = mock(ChatInboundPipeline.class);
    private final ZaloBotInboundAdapter adapter = mock(ZaloBotInboundAdapter.class);
    private final TenantStatusGuard tenantStatusGuard = mock(TenantStatusGuard.class);
    private final ChannelMediaStorage mediaStorage = mock(ChannelMediaStorage.class);

    {
        // Run the real URL-or-key choice; it delegates legacy URLs to the stubbed fetchForUpload.
        org.mockito.Mockito.when(mediaStorage.fetchAttachment(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenCallRealMethod();
    }
    private final ChannelDeliveryTracker deliveryTracker = mock(ChannelDeliveryTracker.class);
    private final ZaloBotService service = new ZaloBotService(repository, apiClient, pipeline, adapter,
            tenantStatusGuard, mediaStorage, deliveryTracker);

    private TenantChannel channel(boolean active) {
        Map<String, Object> config = new HashMap<>();
        config.put(ZaloBotService.CONFIG_BOT_TOKEN, TOKEN);
        config.put(ZaloBotService.CONFIG_WEBHOOK_SECRET, "secret-1");
        return TenantChannel.builder().id("channel-1").tenantId("tenant-1").channelType(ChannelType.ZALO_BOT)
                .isActive(active).config(config).build();
    }

    private ZaloBotUpdate update(String chatType, boolean fromBot) {
        ZaloBotMessage message = ZaloBotMessage.builder()
                .messageId("m-1")
                .from(ZaloBotUser.builder().id("u-1").displayName("Lan").isBot(fromBot).build())
                .chat(ZaloBotChat.builder().id("u-1").chatType(chatType).build())
                .text("Xin chào")
                .build();
        return ZaloBotUpdate.builder().eventName("message.text.received").message(message).build();
    }

    @Test
    void redeliveredMessageIsDroppedBeforeTouchingPipeline() {
        when(tenantStatusGuard.isTenantActive("tenant-1")).thenReturn(true);
        when(deliveryTracker.claimInboundEvent("channel-1", "receive:m-1")).thenReturn(false);

        service.handleUpdate(channel(true), update("PRIVATE", false));

        verify(adapter, never()).toMessage(any(), any());
        verify(pipeline, never()).accept(any(InboundChatMessage.class));
    }

    @Test
    void failedProcessingReleasesClaimSoRetryCanRun() {
        when(tenantStatusGuard.isTenantActive("tenant-1")).thenReturn(true);
        when(deliveryTracker.claimInboundEvent("channel-1", "receive:m-1")).thenReturn(true);
        when(pipeline.accept(any(InboundChatMessage.class))).thenThrow(new IllegalStateException("down"));
        when(adapter.toMessage(any(), any())).thenReturn(InboundChatMessage.builder().build());

        assertThatThrownBy(() -> service.handleUpdate(channel(true), update("PRIVATE", false)))
                .isInstanceOf(IllegalStateException.class);
        verify(deliveryTracker).releaseInboundEvent("channel-1", "receive:m-1");
    }

    @Test
    void privateMessageGoesToPipeline() {
        when(tenantStatusGuard.isTenantActive("tenant-1")).thenReturn(true);
        when(deliveryTracker.claimInboundEvent("channel-1", "receive:m-1")).thenReturn(true);
        TenantChannel channel = channel(true);
        ZaloBotUpdate update = update("PRIVATE", false);
        InboundChatMessage inbound = InboundChatMessage.builder().channel(channel).build();
        when(adapter.toMessage(channel, update)).thenReturn(inbound);

        service.handleUpdate(channel, update);

        verify(pipeline).accept(inbound);
    }

    @Test
    void groupBotAndInactiveChannelMessagesAreIgnored() {
        when(tenantStatusGuard.isTenantActive("tenant-1")).thenReturn(true);

        service.handleUpdate(channel(true), update("GROUP", false));
        service.handleUpdate(channel(true), update("PRIVATE", true));
        service.handleUpdate(channel(false), update("PRIVATE", false));

        verify(adapter, never()).toMessage(any(), any());
    }

    @Test
    void webhookSecretMustMatch() {
        when(repository.findById("channel-1")).thenReturn(Optional.of(channel(true)));

        assertThat(service.assertWebhookSecret("channel-1", "secret-1").getId()).isEqualTo("channel-1");
        assertThatThrownBy(() -> service.assertWebhookSecret("channel-1", "secret-2"))
                .isInstanceOf(InvalidWebhookSecretException.class);
        assertThatThrownBy(() -> service.assertWebhookSecret("channel-1", null))
                .isInstanceOf(InvalidWebhookSecretException.class);
    }

    @Test
    void longTextIsSplitAt2000Characters() {
        String text = "a".repeat(1500) + " " + "b".repeat(1500);

        List<String> parts = ZaloBotService.splitText(text);

        assertThat(parts).hasSize(2);
        assertThat(parts).allMatch(part -> part.length() <= ZaloBotService.MAX_TEXT_LENGTH);
        assertThat(String.join(" ", parts)).isEqualTo(text);
    }

    @Test
    void sendTextReportsProgressForEachPart() {
        when(apiClient.sendMessage(eq(TOKEN), eq("u-1"), anyString()))
                .thenReturn(ZaloBotSentMessage.builder().messageId("z-1").build());
        List<Integer> progress = new ArrayList<>();

        String messageId = service.sendOutboundText(channel(true), "u-1", "x".repeat(4500), 0, progress::add);

        assertThat(messageId).isEqualTo("z-1");
        assertThat(progress).containsExactly(1, 2, 3);
    }

    @Test
    void shortTextAlsoReportsProgress() {
        var progress = new ArrayList<Integer>();
        service.sendOutboundText(channel(true), "u-1", "SOLID", 0, progress::add);
        assertThat(progress).containsExactly(1);
    }

    @Test
    void imagesUseSendPhotoAndDocumentsUseSendFile() {
        when(mediaStorage.fetchForUpload("https://s3/a")).thenReturn(new MediaContent(new byte[10], "image/png"));
        when(mediaStorage.fetchForUpload("https://s3/b")).thenReturn(new MediaContent(new byte[10], "application/pdf"));

        service.sendOutboundAttachments(channel(true), "u-1", List.of(
                MessageAttachmentEvent.builder().fileUrl("https://s3/a").fileName("anh.png").build(),
                MessageAttachmentEvent.builder().fileUrl("https://s3/b").fileName("bao-cao").build()), null, 0, null);

        verify(apiClient).sendPhoto(eq(TOKEN), eq("u-1"), any(), eq("anh.png"), eq("image/png"), isNull());
        verify(apiClient).sendFile(eq(TOKEN), eq("u-1"), any(), eq("bao-cao.pdf"), eq("application/pdf"), isNull());
    }

    @Test
    void captionGoesOnlyWithFirstAttachment() {
        when(mediaStorage.fetchForUpload("https://s3/a")).thenReturn(new MediaContent(new byte[10], "image/png"));

        service.sendOutboundAttachments(channel(true), "u-1", List.of(
                MessageAttachmentEvent.builder().fileUrl("https://s3/a").fileName("anh.png").build()),
                "Ảnh sản phẩm bạn hỏi", 0, null);

        verify(apiClient).sendPhoto(eq(TOKEN), eq("u-1"), any(), eq("anh.png"), eq("image/png"),
                eq("Ảnh sản phẩm bạn hỏi"));
    }

    @Test
    void captionFitsOnlyShortTextWithSingleAttachment() {
        MessageAttachmentEvent one = MessageAttachmentEvent.builder().fileUrl("https://s3/a").build();

        assertThat(ZaloBotService.fitsCaption("Xin chào", List.of(one))).isTrue();
        assertThat(ZaloBotService.fitsCaption("Xin chào", List.of(one, one))).isFalse();
        assertThat(ZaloBotService.fitsCaption("x".repeat(2001), List.of(one))).isFalse();
        assertThat(ZaloBotService.fitsCaption("  ", List.of(one))).isFalse();
    }

    @Test
    void unsupportedFileTypeFailsWithoutCallingZalo() {
        when(mediaStorage.fetchForUpload("https://s3/c"))
                .thenReturn(new MediaContent(new byte[10], "application/x-msdownload"));

        assertThatThrownBy(() -> service.sendOutboundAttachments(channel(true), "u-1", List.of(
                MessageAttachmentEvent.builder().fileUrl("https://s3/c").fileName("setup.exe").build()), null, 0, null))
                .isInstanceOf(MediaTransferException.class);
        verify(apiClient, never()).sendFile(anyString(), anyString(), any(), anyString(), anyString(), any());
    }

    @Test
    void registerWebhookStoresBotInfoAndKeepsVerification() {
        ReflectionTestUtils.setField(service, "webhookPublicBaseUrl", "https://hub.example.com/");
        TenantChannel channel = channel(true);
        channel.getConfig().remove(ZaloBotService.CONFIG_WEBHOOK_SECRET);
        when(apiClient.getMe(TOKEN)).thenReturn(ZaloBotInfo.builder().id("239144385876117864")
                .displayName("Bot nexushub").accountType("BASIC").build());
        when(apiClient.setWebhook(eq(TOKEN), anyString(), anyString())).thenReturn(ZaloBotWebhookInfo.builder()
                .verification(ZaloBotWebhookVerification.builder().ok(false).outcome("webhook.err.tls").build())
                .build());

        ZaloBotWebhookVerification verification = service.registerWebhook(channel);

        verify(apiClient).setWebhook(eq(TOKEN),
                eq("https://hub.example.com/api/v1/public/zalo-bot/webhook/channel-1"), anyString());
        assertThat(verification.getOutcome()).isEqualTo("webhook.err.tls");
        assertThat(channel.getConfig())
                .containsEntry(ZaloBotService.CONFIG_BOT_NAME, "Bot nexushub")
                .containsEntry(ZaloBotService.CONFIG_ACCOUNT_TYPE, "BASIC")
                .containsKey(ZaloBotService.CONFIG_WEBHOOK_SECRET);
        assertThat(String.valueOf(channel.getConfig().get(ZaloBotService.CONFIG_WEBHOOK_SECRET)).length())
                .isBetween(8, 256);
    }

    @Test
    void connectionWithoutWebhookIsNotConnected() {
        ReflectionTestUtils.setField(service, "webhookPublicBaseUrl", "https://hub.example.com");
        when(apiClient.getWebhookInfo(TOKEN)).thenReturn(null);

        var status = service.describeConnection(channel(true));

        assertThat(status.isConnected()).isFalse();
        assertThat(status.getMessage()).contains("chưa gắn webhook");
    }
}
