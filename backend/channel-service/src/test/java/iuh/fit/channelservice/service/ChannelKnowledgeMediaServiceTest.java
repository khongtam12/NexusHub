package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.HttpDownloader;
import iuh.fit.channelservice.client.KnowledgeClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.StorageClient;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.dto.event.MessageCreatedEvent;
import iuh.fit.channelservice.exception.KnowledgeMediaDownloadException;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ChannelKnowledgeMediaServiceTest {
    private final KnowledgeClient knowledge = mock(KnowledgeClient.class);
    private final MessageClient messages = mock(MessageClient.class);
    private final HttpDownloader downloader = mock(HttpDownloader.class);
    private final StorageClient storage = mock(StorageClient.class);
    private final ChannelKnowledgeMediaService service = new ChannelKnowledgeMediaService(knowledge, messages,
            "https://nexus.example", 600, "test-secret-long-enough-for-url-signing");
    private final ChannelMediaStorage media = new ChannelMediaStorage(storage, downloader, 100, 100,
            List.of(".amazonaws.com"), null, false, service);

    @Test
    void routesGeneratedKnowledgeAttachmentInternallyWithoutDownloadingItsPublicUrl() {
        var payload = Map.<String, Object>of("knowledgeMedia",
                List.of(Map.of("assetId", "asset", "label", "SOLID diagram", "contentType", "image/png")));
        var event = MessageCreatedEvent.builder().messageId("msg").tenantId("tenant").payload(payload).build();
        var attachment = service.outboundAttachments(event).get(0);
        assertThat(attachment.getFileUrl()).startsWith("https://nexus.example/api/v1/public/channel-media/msg/asset?");
        when(messages.getMessageById("msg")).thenReturn(Map.of("data", Map.of("tenant_id", "tenant", "payload", payload)));
        when(knowledge.downloadMedia("tenant", "asset")).thenReturn(ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG).body(new byte[] {1, 2, 3}));

        assertThat(media.fetchAttachment("tenant", attachment).bytes()).containsExactly((byte) 1, (byte) 2, (byte) 3);
        assertThat(ChannelMediaStorage.outboundFileName(attachment, "image/png")).isEqualTo("SOLID diagram.png");
        verifyNoInteractions(downloader, storage);
    }

    @Test
    void rejectsAnotherTenantAndAssetsNotAttachedToTheStoredMessage() {
        when(messages.getMessageById("msg")).thenReturn(Map.of("tenantId", "other", "payload",
                Map.of("knowledgeMedia", List.of(Map.of("assetId", "different")))));
        var ref = new MessageAttachmentEvent.KnowledgeMediaRef("msg", "asset");
        assertThatThrownBy(() -> service.downloadForOutbound("tenant", ref, 100))
                .isInstanceOf(KnowledgeMediaDownloadException.class);
        assertThatThrownBy(() -> service.downloadForOutbound("other", ref, 100))
                .isInstanceOf(KnowledgeMediaDownloadException.class);
        verifyNoInteractions(knowledge);
    }

    @Test
    void inboundEventJsonCannotSetInternalKnowledgeReference() {
        var attachment = JsonMapper.builder().build().readValue("""
                {"file_url":"https://example.test/image.png",
                 "knowledgeMediaRef":{"messageId":"msg","assetId":"asset"}}
                """, MessageAttachmentEvent.class);
        assertThat(attachment.getKnowledgeMediaRef()).isNull();
    }
}
