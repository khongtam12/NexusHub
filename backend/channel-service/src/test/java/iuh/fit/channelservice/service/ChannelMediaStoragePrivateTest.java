package iuh.fit.channelservice.service;

import com.sun.net.httpserver.HttpServer;
import feign.FeignException;
import feign.Request;
import iuh.fit.channelservice.client.HttpDownloader;
import iuh.fit.channelservice.client.StorageClient;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.chat.MediaStorageRequest;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.exception.MediaTransferException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChannelMediaStoragePrivateTest {

    private static final String TOKEN = "internal-test-token";
    private static final String V2_KEY = "chat/attachments/v2/tenant-a/123e4567-e89b-12d3-a456-426614174000_photo.jpg";

    private HttpServer server;
    private String baseUrl;
    private final AtomicReference<Map<String, String>> uploadHeaders = new AtomicReference<>();
    private final AtomicReference<byte[]> uploadBody = new AtomicReference<>();
    private final StorageClient storageClient = mock(StorageClient.class);
    private final HttpDownloader downloader = new HttpDownloader(Duration.ofSeconds(2), Duration.ofSeconds(5));

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/put", exchange -> {
            Map<String, String> headers = new HashMap<>();
            exchange.getRequestHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values.get(0)));
            uploadHeaders.set(headers);
            uploadBody.set(exchange.getRequestBody().readAllBytes());
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private ChannelMediaStorage storage(String token, boolean enabled) {
        return new ChannelMediaStorage(storageClient, downloader, 1024, 2048, List.of(".amazonaws.com"), token, enabled);
    }

    private static MediaStorageRequest request(String fileName, String mime) {
        return new MediaStorageRequest("telegram", "tenant-a", "channel-1", "msg-1", fileName, mime);
    }

    private StorageClient.PrivateChatUpload grant(String key) {
        return new StorageClient.PrivateChatUpload(key, baseUrl + "/put", Instant.now().plusSeconds(300),
                Map.of("If-None-Match", List.of("*"), "Content-Type", List.of("image/jpeg"), "host", List.of("x")));
    }

    @Test
    void privateStoreWritesV2ObjectWithSignedHeadersAndReturnsNoUrl() {
        when(storageClient.createPrivateChatUpload(eq(TOKEN), any())).thenReturn(grant(V2_KEY));
        byte[] bytes = "jpeg-bytes".getBytes(StandardCharsets.UTF_8);

        var stored = storage(TOKEN, true).storeBytes(bytes, "image/jpeg", request("photo.jpg", "image/jpeg"));

        assertThat(stored.fileUrl()).isEmpty();
        assertThat(stored.storageKey()).isEqualTo(V2_KEY);
        assertThat(stored.mimeType()).isEqualTo("image/jpeg");
        assertThat(uploadBody.get()).isEqualTo(bytes);
        assertThat(uploadHeaders.get()).containsEntry("if-none-match", "*").containsEntry("content-type", "image/jpeg");
        verify(storageClient).createPrivateChatUpload(TOKEN,
                new StorageClient.PrivateChatUploadRequest("tenant-a", "photo.jpg", "image/jpeg", (long) bytes.length));
        verify(storageClient, never()).getPresignedUrl(anyString(), anyString());
    }

    @Test
    void typeOutsideStorageAllowlistIsKeptAsDownload() {
        var badRequest = new FeignException.BadRequest("rejected",
                Request.create(Request.HttpMethod.POST, "/", Map.of(), null, StandardCharsets.UTF_8, null), null, null);
        when(storageClient.createPrivateChatUpload(TOKEN,
                new StorageClient.PrivateChatUploadRequest("tenant-a", "sticker.tgs", "application/x-tgsticker", 3L)))
                .thenThrow(badRequest);
        when(storageClient.createPrivateChatUpload(TOKEN,
                new StorageClient.PrivateChatUploadRequest("tenant-a", "sticker.tgs", "application/octet-stream", 3L)))
                .thenReturn(grant("chat/attachments/v2/tenant-a/123e4567-e89b-12d3-a456-426614174000_sticker.tgs"));

        var stored = storage(TOKEN, true).storeBytes(new byte[] {1, 2, 3}, "application/x-tgsticker",
                request("sticker.tgs", null));

        assertThat(stored.mimeType()).isEqualTo("application/octet-stream");
        assertThat(uploadHeaders.get()).containsEntry("content-type", "application/octet-stream");
    }

    @Test
    void grantForAnotherTenantIsRejected() {
        when(storageClient.createPrivateChatUpload(eq(TOKEN), any()))
                .thenReturn(grant("chat/attachments/v2/tenant-b/123e4567-e89b-12d3-a456-426614174000_x.jpg"));

        assertThatThrownBy(() -> storage(TOKEN, true).storeBytes(new byte[] {1}, "image/jpeg", request("x.jpg", null)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(uploadBody.get()).isNull();
    }

    @Test
    void flagWithoutUsableTokenKeepsLegacyPublicFlow() {
        when(storageClient.getPresignedUrl(anyString(), anyString())).thenReturn(Map.of(
                "uploadUrl", baseUrl + "/put", "fileUrl", "https://bucket.s3.amazonaws.com/stored"));

        for (String token : new String[] {null, "", "desk-internal-storage-token"}) {
            var media = storage(token, true);
            assertThat(media.privateAttachmentsEnabled()).isFalse();
            assertThat(media.storeBytes(new byte[] {1}, "image/png", request("a.png", null)).fileUrl())
                    .isEqualTo("https://bucket.s3.amazonaws.com/stored");
        }
        verify(storageClient, never()).createPrivateChatUpload(anyString(), any());
    }

    @Test
    void fetchAttachmentReadsV2ByKeyEvenWhenTheEventCarriesAUrl() {
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("application/pdf"));
        when(storageClient.getPrivateChatObject(TOKEN, "tenant-a", V2_KEY, false))
                .thenReturn(new ResponseEntity<>(new byte[] {9, 9}, headers, 200));
        var attachment = MessageAttachmentEvent.builder().storageKey(V2_KEY).fileUrl("https://evil.example/x").build();

        MediaContent content = storage(TOKEN, true).fetchAttachment("tenant-a", attachment);

        assertThat(content.bytes()).containsExactly(9, 9);
        assertThat(content.contentType()).isEqualTo("application/pdf");
    }

    @Test
    void fetchAttachmentChoosesLegacyUrlOrTenantBoundKey() {
        var media = storage(TOKEN, true);

        // A legacy record with a URL keeps using it: the object may not be copied to the new bucket yet.
        var withUrl = MessageAttachmentEvent.builder().storageKey("telegram/tenant-a/c/m/a.jpg")
                .fileUrl("https://evil.example.com/a.jpg").build();
        assertThatThrownBy(() -> media.fetchAttachment("tenant-a", withUrl))
                .isInstanceOf(MediaTransferException.class); // host allowlist still applies
        verify(storageClient, never()).getPrivateChatObject(anyString(), anyString(), anyString(), anyBoolean());

        // A tenant-bound legacy key without a URL is read by key; storage-service checks the tenant.
        when(storageClient.getPrivateChatObject(TOKEN, "tenant-a", "telegram/tenant-a/c/m/a.jpg", true))
                .thenReturn(ResponseEntity.ok(new byte[] {1}));
        var keyOnly = MessageAttachmentEvent.builder().storageKey("telegram/tenant-a/c/m/a.jpg").build();
        assertThat(media.fetchAttachment("tenant-a", keyOnly).bytes()).containsExactly(1);

        // A tenantless legacy key proves nothing about ownership without its URL.
        var tenantless = MessageAttachmentEvent.builder()
                .storageKey("chat/attachments/123e4567-e89b-12d3-a456-426614174000_a.png").build();
        assertThatThrownBy(() -> media.fetchAttachment("tenant-a", tenantless))
                .isInstanceOf(MediaTransferException.class);

        assertThatThrownBy(() -> media.fetchAttachment("tenant-a", MessageAttachmentEvent.builder().build()))
                .isInstanceOf(MediaTransferException.class);
    }

    @Test
    void fetchByKeyHidesStorageErrorsAndEnforcesSizeLimit() {
        var notFound = new FeignException.NotFound("secret body with key",
                Request.create(Request.HttpMethod.GET, "/", Map.of(), null, StandardCharsets.UTF_8, null), null, null);
        when(storageClient.getPrivateChatObject(TOKEN, "tenant-a", V2_KEY, false)).thenThrow(notFound);
        assertThatThrownBy(() -> storage(TOKEN, true).fetchByKey("tenant-a", V2_KEY, false))
                .isInstanceOf(MediaTransferException.class)
                .hasMessageNotContaining("secret").hasMessageNotContaining(V2_KEY);

        when(storageClient.getPrivateChatObject(TOKEN, "tenant-a", "big", false))
                .thenReturn(ResponseEntity.ok(new byte[4096]));
        assertThatThrownBy(() -> storage(TOKEN, true).fetchByKey("tenant-a", "big", false))
                .isInstanceOf(MediaTransferException.class);

        assertThatThrownBy(() -> storage(null, false).fetchByKey("tenant-a", V2_KEY, false))
                .isInstanceOf(MediaTransferException.class);
    }

    @Test
    void logosBehindTheRedirectEndpointAreReadByKeyOthersByAllowlistedDownload() {
        String key = "public/brand/tenant-a/123e4567-e89b-12d3-a456-426614174000_logo.png";
        when(storageClient.getPrivateChatObject(TOKEN, "tenant-a", key, false))
                .thenReturn(ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(new byte[] {9}));

        var logo = storage(TOKEN, true).fetchImageAsset("tenant-a", "http://localhost:8080/api/v1/public/assets/" + key);

        assertThat(logo.bytes()).containsExactly(9);
        // Anything else must pass the download host allowlist, which refuses our own gateway.
        assertThatThrownBy(() -> storage(TOKEN, true).fetchImageAsset("tenant-a",
                "http://localhost:8080/api/v1/public/assets/chat/attachments/v2/tenant-a/x_a.png"))
                .isInstanceOf(MediaTransferException.class);
        verify(storageClient, never()).getPrivateChatObject(anyString(), anyString(),
                eq("chat/attachments/v2/tenant-a/x_a.png"), anyBoolean());
    }
}
