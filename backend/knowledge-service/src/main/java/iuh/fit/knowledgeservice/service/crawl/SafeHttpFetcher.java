package iuh.fit.knowledgeservice.service.crawl;

import iuh.fit.knowledgeservice.service.SsrfGuard;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Giai đoạn D (knowledge-w1-master-execution-plan-v1.0.md) -- ĐƯỜNG FETCH
 * DUY NHẤT của knowledge-service ra Internet.
 *
 * <p>Tách ra từ {@code KnowledgeSourceService.fetchBytesSafely()} (bản gốc
 * Epic 6) chứ KHÔNG viết mới: yêu cầu tường minh của D4 là "mọi request đi
 * qua fetchBytesSafely() có sẵn... không viết đường fetch thứ hai". Crawler
 * tự mở HttpClient riêng là một lỗ hổng SSRF -- SsrfGuard chỉ có tác dụng
 * nếu KHÔNG có đường vòng nào khác.
 *
 * <p>Giữ nguyên phần cốt lõi của bản gốc: tự follow redirect thủ công và
 * validate lại qua {@link SsrfGuard} ở MỖI hop (không chỉ hop đầu) -- 1 URL
 * công khai hợp lệ redirect 3xx sang IP nội bộ sẽ vô hiệu hoá SsrfGuard nếu
 * giao việc follow redirect cho HttpClient.
 *
 * <p>Bổ sung ở D4 (§4.6 v0.1 -- "lịch sự với web công khai", bắt buộc):
 * User-Agent tường minh, nhịp tối thiểu 1 giây/host, tôn trọng
 * {@code Retry-After} khi gặp 429/503, timeout 20s mỗi request.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SafeHttpFetcher {

    public static final String USER_AGENT = "NexusHubBot/1.0 (+https://nexushub.example/bot)";

    private static final int MAX_REDIRECT_HOPS = 5;
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(20);
    /** §4.6 v0.1 -- tối thiểu 1 giây giữa 2 request tới CÙNG host. */
    private static final long MIN_INTERVAL_PER_HOST_MS = 1000L;
    private static final int MAX_RETRY_AFTER_ATTEMPTS = 2;
    private static final long MAX_RETRY_AFTER_WAIT_MS = 60_000L;

    // Không dùng HttpClient.followRedirects(NORMAL) -- xem javadoc lớp.
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(REQUEST_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private final Map<String, Long> lastRequestAtByHost = new ConcurrentHashMap<>();

    @Getter
    public static class FetchResult {
        private final byte[] body;
        private final String contentType;
        private final String finalUrl;

        public FetchResult(byte[] body, String contentType, String finalUrl) {
            this.body = body;
            this.contentType = contentType;
            this.finalUrl = finalUrl;
        }

        public boolean isHtml() {
            return contentType != null && contentType.toLowerCase(Locale.ROOT).contains("text/html");
        }
    }

    /** Giữ đúng chữ ký cũ để nơi chỉ cần bytes (PDF) không phải đổi gì. */
    public byte[] fetchBytes(String url) throws IOException, InterruptedException {
        return fetch(url).getBody();
    }

    public FetchResult fetch(String url) throws IOException, InterruptedException {
        String currentUrl = url;
        for (int hop = 0; hop < MAX_REDIRECT_HOPS; hop++) {
            // Validate lại ở TỪNG hop, không chỉ hop đầu.
            SsrfGuard.assertPublicHttpUrl(currentUrl);
            throttlePerHost(currentUrl);

            HttpResponse<byte[]> response = sendWithRetryAfter(currentUrl);
            int status = response.statusCode();

            if (status >= 300 && status < 400) {
                String location = response.headers().firstValue("Location")
                        .orElseThrow(() -> new IOException("Redirect (HTTP " + status + ") thiếu header Location"));
                currentUrl = URI.create(currentUrl).resolve(location).toString();
                continue;
            }
            if (status >= 400) {
                throw new IOException("Tải thất bại, HTTP " + status + " (" + currentUrl + ")");
            }
            return new FetchResult(
                    response.body(),
                    response.headers().firstValue("Content-Type").orElse(null),
                    currentUrl);
        }
        throw new IOException("Quá nhiều redirect (>" + MAX_REDIRECT_HOPS
                + ") -- dừng lại để tránh vòng lặp/SSRF qua chuỗi redirect");
    }

    private HttpResponse<byte[]> sendWithRetryAfter(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", USER_AGENT)
                .timeout(REQUEST_TIMEOUT)
                .GET()
                .build();

        // Log ở mức DEBUG kèm mốc thời gian -- đây là cách kiểm chứng nhịp
        // >=1s/host (§D Xác nhận #4) mà không phải bắc cầu đo từ bên ngoài.
        log.debug("[crawl-fetch] {} {}", System.currentTimeMillis(), url);

        HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
        for (int attempt = 0; attempt < MAX_RETRY_AFTER_ATTEMPTS; attempt++) {
            int status = response.statusCode();
            if (status != 429 && status != 503) {
                return response;
            }
            long waitMs = parseRetryAfterMs(response.headers().firstValue("Retry-After").orElse(null));
            log.info("HTTP {} từ {} -- đợi {}ms theo Retry-After rồi thử lại (lần {}/{})",
                    status, url, waitMs, attempt + 1, MAX_RETRY_AFTER_ATTEMPTS);
            Thread.sleep(waitMs);
            throttlePerHost(url);
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
        }
        return response;
    }

    // Thiếu/không parse được Retry-After -> lùi về đúng nhịp tối thiểu, không
    // đoán một con số lớn hơn. Có giá trị -> tôn trọng nhưng chặn trần 60s
    // (§4.6 v0.1) để 1 site chỉ định "Retry-After: 3600" không treo cả run.
    private long parseRetryAfterMs(String headerValue) {
        if (headerValue == null || headerValue.isBlank()) {
            return MIN_INTERVAL_PER_HOST_MS;
        }
        try {
            long seconds = Long.parseLong(headerValue.trim());
            return Math.min(Math.max(seconds, 1) * 1000L, MAX_RETRY_AFTER_WAIT_MS);
        } catch (NumberFormatException e) {
            // Dạng HTTP-date cũng hợp lệ theo RFC; không parse ở đây, dùng
            // trần an toàn thay vì bỏ qua hoàn toàn.
            return Math.min(5_000L, MAX_RETRY_AFTER_WAIT_MS);
        }
    }

    /**
     * Chặn cho tới khi đủ {@value #MIN_INTERVAL_PER_HOST_MS}ms kể từ request
     * trước tới cùng host. Đồng bộ trên chuỗi host (intern) -- 2 run song
     * song cùng crawl 1 site vẫn giữ đúng nhịp chung, không phải mỗi run một
     * nhịp riêng.
     */
    private void throttlePerHost(String url) throws InterruptedException {
        String host = UrlNormalizer.hostOf(url).orElse(null);
        if (host == null) {
            return;
        }
        synchronized (host.intern()) {
            Long last = lastRequestAtByHost.get(host);
            long now = System.currentTimeMillis();
            if (last != null) {
                long elapsed = now - last;
                if (elapsed < MIN_INTERVAL_PER_HOST_MS) {
                    Thread.sleep(MIN_INTERVAL_PER_HOST_MS - elapsed);
                }
            }
            lastRequestAtByHost.put(host, System.currentTimeMillis());
        }
    }
}
