package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.StorageClient;
import iuh.fit.channelservice.dto.chat.MediaStorageRequest;
import iuh.fit.channelservice.dto.chat.StoredMedia;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.util.WidgetUploadToken;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WidgetAttachmentServiceTest {

    private static final String SECRET = "test-only-widget-secret-0123456789abcdef";
    private static final String KEY = "chat/attachments/v2/tenant-1/123e4567-e89b-12d3-a456-426614174000_photo.png";

    private final ChannelMediaStorage mediaStorage = mock(ChannelMediaStorage.class);
    private final StorageClient storageClient = mock(StorageClient.class);
    private final MessageClient messageClient = mock(MessageClient.class);
    private final WidgetAttachmentService service =
            new WidgetAttachmentService(mediaStorage, storageClient, messageClient, "internal-token", SECRET);
    private final TenantChannel channel = TenantChannel.builder().id("channel-1").tenantId("tenant-1")
            .channelType(ChannelType.WEB_WIDGET).isActive(true).build();

    @Test
    void uploadStoresFileAndTokenOnlyWorksForTheSameVisitorAndChannel() {
        when(mediaStorage.storeBytes(any(), eq("image/png"), any()))
                .thenReturn(new StoredMedia("", KEY, "image/png", 3));

        // The browser reported a wrong type; the extension decides.
        var response = service.upload(channel, "guest-1", "photo.png", "application/octet-stream", new byte[] {1, 2, 3});
        String token = (String) response.get("uploadToken");

        var attachments = service.attachmentsFromTokens(channel, "guest-1", List.of(token));
        assertThat(attachments).singleElement().satisfies(att -> {
            assertThat(att.get("storage_key")).isEqualTo(KEY);
            assertThat(att.get("file_url")).isEqualTo("");
            assertThat(att.get("mime_type")).isEqualTo("image/png");
            assertThat(att.get("attachment_kind")).isEqualTo("image");
            assertThat((String) att.get("id")).hasSize(36);
        });
        verify(mediaStorage).storeBytes(any(), eq("image/png"),
                eq(new MediaStorageRequest("widget", "tenant-1", "channel-1", "guest-1", "photo.png", "image/png")));

        assertThatThrownBy(() -> service.attachmentsFromTokens(channel, "guest-2", List.of(token)))
                .isInstanceOf(IllegalArgumentException.class);
        var otherChannel = TenantChannel.builder().id("channel-2").tenantId("tenant-1").build();
        assertThatThrownBy(() -> service.attachmentsFromTokens(otherChannel, "guest-1", List.of(token)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.attachmentsFromTokens(channel, "guest-1", List.of(token, token)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.attachmentsFromTokens(channel, "guest-1", List.of(token + "x")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void uploadRejectsUnsupportedTypesAndOversizedFiles() {
        assertThatThrownBy(() -> service.upload(channel, "guest-1", "page.html", "text/html", new byte[] {1}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.upload(channel, "guest-1", "logo.svg", "image/svg+xml", new byte[] {1}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.upload(channel, "guest-1", "noext", "image/png", new byte[] {1}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.upload(channel, "guest-1", "big.pdf", "application/pdf",
                new byte[(int) WidgetAttachmentService.MAX_WIDGET_FILE_BYTES + 1]))
                .isInstanceOf(IllegalArgumentException.class);
        verify(mediaStorage, never()).storeBytes(any(), anyString(), any());
    }

    @Test
    void expiredOrForgedTokensAreRejected() {
        long past = Instant.now().getEpochSecond() - 1;
        String expired = WidgetUploadToken.issue(SECRET, new WidgetUploadToken.Claims("channel-1", "guest-1", KEY, "",
                "a.png", "image/png", 1, past));
        assertThatThrownBy(() -> service.attachmentsFromTokens(channel, "guest-1", List.of(expired)))
                .isInstanceOf(IllegalArgumentException.class);

        String otherSecret = WidgetUploadToken.issue("another-secret-that-is-long-enough-123", new WidgetUploadToken.Claims(
                "channel-1", "guest-1", KEY, "", "a.png", "image/png", 1, past + 3600));
        assertThatThrownBy(() -> service.attachmentsFromTokens(channel, "guest-1", List.of(otherSecret)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void linksAreSignedOnlyForTheVisitorsConversationAndNeverForInternalNotes() {
        var attachments = List.of(
                Map.of("id", "a1", "storage_key", KEY, "mime_type", "image/png", "file_name", "photo.png"),
                Map.of("storage_key", "widget/tenant-1/channel-1/1732950000000_1a2b3c4d_doc.pdf",
                        "mime_type", "application/pdf", "file_name", "doc.pdf"),
                Map.of("storage_key", "chat/attachments/v2/tenant-2/x_other.png", "mime_type", "image/png"),
                Map.of("storage_key", "chat/attachments/123e4567-e89b-12d3-a456-426614174000_old.png"),
                Map.of("file_url", "https://bucket.s3.amazonaws.com/old.png"));
        when(messageClient.getMessageById("m1")).thenReturn(Map.of("data", Map.of("conversation_id", "conv-1",
                "tenant_id", "tenant-1", "direction", "OUTBOUND", "is_internal", false, "attachments", attachments)));
        Instant expires = Instant.now().plusSeconds(300);
        when(storageClient.createPrivateChatRead(eq("internal-token"), any()))
                .thenReturn(new StorageClient.PrivateChatRead("https://s3.example/signed", expires));

        var links = service.links(channel, "conv-1", "m1");

        assertThat(links).extracting(link -> link.get("index")).containsExactly(0, 1);
        assertThat(links.get(0)).containsEntry("id", "a1").containsEntry("expiresAt", expires.toString());
        verify(storageClient).createPrivateChatRead("internal-token", new StorageClient.PrivateChatReadRequest(
                "tenant-1", KEY, "image/png", "photo.png", null, 300, false));
        verify(storageClient).createPrivateChatRead("internal-token", new StorageClient.PrivateChatReadRequest(
                "tenant-1", "widget/tenant-1/channel-1/1732950000000_1a2b3c4d_doc.pdf", "application/pdf",
                "doc.pdf", null, 300, true));

        assertThatThrownBy(() -> service.links(channel, "conv-2", "m1")).isInstanceOf(IllegalArgumentException.class);

        when(messageClient.getMessageById("note")).thenReturn(Map.of("data", Map.of("conversation_id", "conv-1",
                "tenant_id", "tenant-1", "direction", "INTERNAL", "is_internal", true, "attachments", attachments)));
        assertThatThrownBy(() -> service.links(channel, "conv-1", "note")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void legacyFlagFollowsTheKeyRules() {
        assertThat(WidgetAttachmentService.legacyFlag("tenant-1", KEY)).isFalse();
        assertThat(WidgetAttachmentService.legacyFlag("tenant-1", "telegram/tenant-1/c/m/u.jpg")).isTrue();
        assertThat(WidgetAttachmentService.legacyFlag("tenant-1", "telegram/tenant-2/c/m/u.jpg")).isNull();
        assertThat(WidgetAttachmentService.legacyFlag("tenant-1", "chat/attachments/v2/tenant-1/a/b.png")).isNull();
        assertThat(WidgetAttachmentService.legacyFlag("tenant-1", "widget/tenant-1/../x/y")).isNull();
        assertThat(WidgetAttachmentService.legacyFlag("tenant-1", "knowledges/pdf/tenant-1/a.pdf")).isNull();
    }
}
