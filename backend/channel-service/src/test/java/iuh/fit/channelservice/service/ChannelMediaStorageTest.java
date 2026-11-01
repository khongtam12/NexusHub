package iuh.fit.channelservice.service;

import com.sun.net.httpserver.HttpServer;
import iuh.fit.channelservice.client.HttpDownloader;
import iuh.fit.channelservice.client.StorageClient;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.chat.MediaStorageRequest;
import iuh.fit.channelservice.dto.chat.StoredMedia;
import iuh.fit.channelservice.exception.MediaTooLargeException;
import iuh.fit.channelservice.exception.MediaTransferException;
import iuh.fit.channelservice.util.FailureClassifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChannelMediaStorageTest {

    private HttpServer server;
    private String baseUrl;
    private final AtomicReference<byte[]> uploadedBody = new AtomicReference<>();
    private final AtomicReference<String> uploadedContentType = new AtomicReference<>();
    private final StorageClient storageClient = mock(StorageClient.class);
    private final HttpDownloader downloader = new HttpDownloader(Duration.ofSeconds(2), Duration.ofSeconds(5));

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/upload-ok", exchange -> {
            uploadedBody.set(exchange.getRequestBody().readAllBytes());
            uploadedContentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.createContext("/upload-fail", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        server.createContext("/declared-large", exchange -> {
            byte[] body = new byte[64];
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.createContext("/chunked-large", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(new byte[64]);
            }
        });
        server.createContext("/missing", exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.createContext("/file", exchange -> {
            byte[] body = "hello".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/plain; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private ChannelMediaStorage storage() {
        return new ChannelMediaStorage(storageClient, downloader, 1024, 2048, List.of(".amazonaws.com"));
    }

    private void stubPresign(String uploadPath) {
        when(storageClient.getPresignedUrl(anyString(), anyString())).thenReturn(Map.of(
                "uploadUrl", baseUrl + uploadPath,
                "fileUrl", "https://bucket.s3.amazonaws.com/stored"));
    }

    @Test
    void store_luuLenStorageVaTraVeThongTinFile() {
        stubPresign("/upload-ok");
        byte[] bytes = {1, 2, 3};

        StoredMedia stored = storage().store(max -> new MediaContent(bytes, "image/png; charset=binary"),
                new MediaStorageRequest("telegram", "tenant-1", "channel-1", "555_42", null, "image/jpeg"));

        assertThat(stored.fileUrl()).isEqualTo("https://bucket.s3.amazonaws.com/stored");
        assertThat(stored.mimeType()).isEqualTo("image/png");
        assertThat(stored.size()).isEqualTo(3);
        assertThat(stored.storageKey()).matches("telegram/tenant-1/channel-1/555_42/[0-9a-f-]{36}\\.png");
        assertThat(uploadedBody.get()).containsExactly(bytes);
        assertThat(uploadedContentType.get()).isEqualTo("image/png");
        verify(storageClient).getPresignedUrl(eq(stored.storageKey()), eq("image/png"));
    }

    @Test
    void store_mimeChungChung_thiDungMimeDuPhongVaDuoiTheoTenFile() {
        stubPresign("/upload-ok");

        StoredMedia stored = storage().store(max -> new MediaContent(new byte[] {1}, "application/octet-stream"),
                new MediaStorageRequest("telegram", "tenant-1", "channel-1", "555_42", "Hop Dong.DOCX",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"));

        assertThat(stored.mimeType())
                .isEqualTo("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        assertThat(stored.storageKey()).endsWith(".docx");
    }

    @Test
    void store_khongCoTenFileVaMimeLa_thiKhongCoDuoi() {
        stubPresign("/upload-ok");

        StoredMedia stored = storage().store(max -> new MediaContent(new byte[] {1}, null),
                new MediaStorageRequest("telegram", "tenant-1", "channel-1", "k", null, null));

        assertThat(stored.mimeType()).isEqualTo("application/octet-stream");
        assertThat(stored.storageKey()).matches(".*/[0-9a-f-]{36}");
    }

    @Test
    void store_keyLamSachKyTuLa() {
        stubPresign("/upload-ok");

        storage().store(max -> new MediaContent(new byte[] {1}, "image/jpeg"),
                new MediaStorageRequest("telegram", "tenant/1", "../channel", "a:b", null, null));

        verify(storageClient).getPresignedUrl(matches("telegram/tenant_1/___channel/a_b/[0-9a-f-]{36}\\.jpg"),
                eq("image/jpeg"));
    }

    @Test
    void store_truyenGioiHanTaiVaoNguon() {
        stubPresign("/upload-ok");
        AtomicReference<Long> limit = new AtomicReference<>();

        storage().store(max -> {
            limit.set(max);
            return new MediaContent(new byte[] {1}, "image/jpeg");
        }, new MediaStorageRequest("telegram", "t", "c", "k", null, null));

        assertThat(limit.get()).isEqualTo(1024L);
    }

    @Test
    void store_noiDungRong_thiNemVaKhongXinPresign() {
        ChannelMediaStorage storage = storage();
        MediaStorageRequest request = new MediaStorageRequest("telegram", "t", "c", "k", null, null);

        assertThatThrownBy(() -> storage.store(max -> new MediaContent(new byte[0], "image/jpeg"), request))
                .isInstanceOf(MediaTransferException.class);
        verify(storageClient, never()).getPresignedUrl(anyString(), anyString());
    }

    @Test
    void store_uploadLoi_thiNemLoiKhongPhaiVinhVien() {
        stubPresign("/upload-fail");
        ChannelMediaStorage storage = storage();
        MediaStorageRequest request = new MediaStorageRequest("telegram", "t", "c", "k", null, null);

        assertThatThrownBy(() -> storage.store(max -> new MediaContent(new byte[] {1}, "image/jpeg"), request))
                .isInstanceOf(MediaTransferException.class)
                .satisfies(ex -> assertThat(FailureClassifier.isPermanentFailure(ex)).isFalse());
    }

    @Test
    void download_contentLengthVuotGioiHan_thiNemTooLarge() {
        URI uri = URI.create(baseUrl + "/declared-large");

        assertThatThrownBy(() -> downloader.download(uri, 10))
                .isInstanceOf(MediaTooLargeException.class)
                .satisfies(ex -> assertThat(FailureClassifier.isPermanentFailure(ex)).isTrue());
    }

    @Test
    void download_streamVuotGioiHan_thiNemTooLarge() {
        URI uri = URI.create(baseUrl + "/chunked-large");

        assertThatThrownBy(() -> downloader.download(uri, 10)).isInstanceOf(MediaTooLargeException.class);
    }

    @Test
    void download_http404_thiLaLoiVinhVien() {
        URI uri = URI.create(baseUrl + "/missing");

        assertThatThrownBy(() -> downloader.download(uri, 10))
                .isInstanceOf(MediaTransferException.class)
                .satisfies(ex -> assertThat(FailureClassifier.isPermanentFailure(ex)).isTrue());
    }

    @Test
    void download_thanhCong_traVeNoiDungVaContentType() {
        MediaContent content = downloader.download(URI.create(baseUrl + "/file"), 10);

        assertThat(new String(content.bytes(), StandardCharsets.UTF_8)).isEqualTo("hello");
        assertThat(content.contentType()).isEqualTo("text/plain; charset=utf-8");
    }

    @Test
    void fetchForUpload_khongPhaiHttps_thiTuChoiVinhVien() {
        ChannelMediaStorage storage = storage();

        assertThatThrownBy(() -> storage.fetchForUpload("http://bucket.s3.amazonaws.com/a.png"))
                .isInstanceOf(MediaTransferException.class)
                .satisfies(ex -> assertThat(FailureClassifier.isPermanentFailure(ex)).isTrue());
    }

    @Test
    void fetchForUpload_hostKhongDuocPhep_thiTuChoiVinhVien() {
        ChannelMediaStorage storage = storage();

        assertThatThrownBy(() -> storage.fetchForUpload("https://evil.example.com/a.png"))
                .isInstanceOf(MediaTransferException.class)
                .satisfies(ex -> assertThat(FailureClassifier.isPermanentFailure(ex)).isTrue());
    }

    @Test
    void fetchForUpload_urlHong_thiTuChoiVinhVien() {
        ChannelMediaStorage storage = storage();

        assertThatThrownBy(() -> storage.fetchForUpload("https://bad host/a.png"))
                .isInstanceOf(MediaTransferException.class);
        assertThatThrownBy(() -> storage.fetchForUpload(null))
                .isInstanceOf(MediaTransferException.class);
    }

    @Test
    void kiemTraHost_theoHauToTenMien() {
        List<String> allowed = List.of(".amazonaws.com", "cdn.example.org");

        assertThat(HttpMediaSource.isAllowedHost("bucket.s3.amazonaws.com", allowed)).isTrue();
        assertThat(HttpMediaSource.isAllowedHost("AMAZONAWS.COM", allowed)).isTrue();
        assertThat(HttpMediaSource.isAllowedHost("img.cdn.example.org", allowed)).isTrue();
        assertThat(HttpMediaSource.isAllowedHost("evilamazonaws.com", allowed)).isFalse();
        assertThat(HttpMediaSource.isAllowedHost("amazonaws.com.evil.net", allowed)).isFalse();
        assertThat(HttpMediaSource.isAllowedHost(null, allowed)).isFalse();
        assertThat(HttpMediaSource.isAllowedHost("bucket.s3.amazonaws.com", List.of())).isFalse();
    }
}
