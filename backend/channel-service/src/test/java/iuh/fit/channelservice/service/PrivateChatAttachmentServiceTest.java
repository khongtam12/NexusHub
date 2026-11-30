package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.StorageClient;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.exception.ChannelApiException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PrivateChatAttachmentServiceTest {
    private static final String KEY = "chat/attachments/v2/tenant-a/7b51adea-49a7-4f98-94d8-991a7ddc7075_photo.png";
    private final MessageClient messages = mock(MessageClient.class);
    private final StorageClient storage = mock(StorageClient.class);
    private final PrivateChatAttachmentService service = new PrivateChatAttachmentService(messages, storage, "test-token");
    private final MessageAttachmentEvent attachment = MessageAttachmentEvent.builder()
            .id("attachment-1").storageKey(KEY).fileUrl("https://event.example/ignored").build();

    @Test
    void verifiesStoredAttachmentAndOnlyUsesStorageUrl() {
        stored("tenant-a", "attachment-1", "image/png", false);
        // Meta fetches asynchronously, so its links last ten minutes; key, type and name come from the event.
        var request = new StorageClient.PrivateChatReadRequest("tenant-a", KEY, null, null, null, 600, false);
        when(storage.createPrivateChatRead("test-token", request)).thenReturn(
                new StorageClient.PrivateChatRead("https://storage.example/object?signed=test", Instant.now().plusSeconds(300)));

        service.verify("tenant-a", "conv", "msg", List.of(attachment));
        assertThat(service.sign("tenant-a", attachment)).isEqualTo("https://storage.example/object?signed=test");
        assertThat(attachment.getFileUrl()).isEqualTo("https://event.example/ignored");
    }

    @Test
    void rejectsCrossTenantWrongAttachmentInternalMessageAndUnsupportedMime() {
        stored("tenant-b", "attachment-1", "image/png", false);
        rejected();
        stored("tenant-a", "wrong-id", "image/png", false);
        rejected();
        stored("tenant-a", "attachment-1", "image/png", true);
        rejected();
        stored("tenant-a", "attachment-1", "image/svg+xml", false);
        rejected();
        stored("tenant-a", "attachment-1", "text/html", false);
        rejected();
        stored("tenant-a", "attachment-1", "application/xml", false);
        rejected();
        stored("tenant-a", "attachment-1", "application/javascript", false);
        rejected();
        verifyNoInteractions(storage);
    }

    @Test
    void acceptsDocumentsAndRejectsEventMimeThatDiffersFromStoredMessage() {
        for (String mime : List.of("application/pdf",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation")) {
            stored("tenant-a", "attachment-1", mime, false);
            service.verify("tenant-a", "conv", "msg", List.of(attachment));
            assertThat(PrivateChatAttachmentService.metaAttachmentType(mime)).isEqualTo("file");
        }

        var spoofed = MessageAttachmentEvent.builder().id("attachment-1").storageKey(KEY).mimeType("image/png").build();
        assertThatThrownBy(() -> service.verify("tenant-a", "conv", "msg", List.of(spoofed)))
                .isInstanceOf(ChannelApiException.class);
    }

    @Test
    void mapsStoredTypesToMetaAttachmentTypes() {
        assertThat(PrivateChatAttachmentService.metaAttachmentType("image/jpeg")).isEqualTo("image");
        assertThat(PrivateChatAttachmentService.metaAttachmentType("video/mp4")).isEqualTo("video");
        assertThat(PrivateChatAttachmentService.metaAttachmentType("audio/ogg")).isEqualTo("audio");
        assertThat(PrivateChatAttachmentService.metaAttachmentType("application/pdf")).isEqualTo("file");
        assertThat(PrivateChatAttachmentService.metaAttachmentType(null)).isEqualTo("file");
    }

    @Test
    void rejectsExpiredUrlAndDoesNotExposeItInError() {
        when(storage.createPrivateChatRead("test-token",
                new StorageClient.PrivateChatReadRequest("tenant-a", KEY, null, null, null, 600, false)))
                .thenReturn(new StorageClient.PrivateChatRead("https://storage.example/object?secret", Instant.EPOCH));
        assertThatThrownBy(() -> service.sign("tenant-a", attachment))
                .isInstanceOf(ChannelApiException.class).hasMessage("Could not sign private chat attachment.");
    }

    private void rejected() {
        assertThatThrownBy(() -> service.verify("tenant-a", "conv", "msg", List.of(attachment)))
                .isInstanceOf(ChannelApiException.class).hasMessage("Private attachment does not match the stored outbound message.");
    }

    private void stored(String tenant, String attachmentId, String mime, boolean internal) {
        when(messages.getMessageById("msg")).thenReturn(Map.of("data", Map.of(
                "id", "msg", "tenant_id", tenant, "conversation_id", "conv",
                "direction", "OUTBOUND", "sender_type", "AGENT", "is_internal", internal,
                "attachments", List.of(Map.of("id", attachmentId, "storage_key", KEY, "mime_type", mime)))));
    }
}
