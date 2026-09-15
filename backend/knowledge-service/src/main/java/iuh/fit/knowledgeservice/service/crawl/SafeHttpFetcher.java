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

@Slf4j
@Component
@RequiredArgsConstructor
public class SafeHttpFetcher {

    public static final String USER_AGENT = "NexusHubBot/1.0 (+https://nexushub.example/bot)";

    private static final int MAX_REDIRECT_HOPS = 5;
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(20);
    private static final long MIN_INTERVAL_PER_HOST_MS = 1000L;
    private static final int MAX_RETRY_AFTER_ATTEMPTS = 2;
    private static final long MAX_RETRY_AFTER_WAIT_MS = 60_000L;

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

    public byte[] fetchBytes(String url) throws IOException, InterruptedException {
        return fetch(url).getBody();
    }

    public FetchResult fetch(String url) throws IOException, InterruptedException {
        String currentUrl = url;
        for (int hop = 0; hop < MAX_REDIRECT_HOPS; hop++) {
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

    private long parseRetryAfterMs(String headerValue) {
        if (headerValue == null || headerValue.isBlank()) {
            return MIN_INTERVAL_PER_HOST_MS;
        }
        try {
            long seconds = Long.parseLong(headerValue.trim());
            return Math.min(Math.max(seconds, 1) * 1000L, MAX_RETRY_AFTER_WAIT_MS);
        } catch (NumberFormatException e) {
            return Math.min(5_000L, MAX_RETRY_AFTER_WAIT_MS);
        }
    }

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
