package iuh.fit.knowledgeservice.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

// Epic 6 -- chặn SSRF cho connector PDF_UPLOAD/WEBSITE_CRAWL. Cả 2 nhận
// URL từ người dùng rồi server tự tải về (java.net.http.HttpClient /
// Jsoup.connect) -- không chặn thì ai đó có thể trỏ vào IP nội bộ (chính
// knowledge-service, postgres, rabbitmq...) để dò mạng nội bộ qua chính
// service này. Phát hiện lúc review chất lượng, không phải lúc thiết kế
// ban đầu ở knowledge-epic6-external-sync-plan-v0.1.md -- ghi nhận đây là
// bổ sung sau, chưa có trong tài liệu đó.
//
// Giới hạn đã biết, cố ý không giải quyết ở P1: DNS rebinding (URL resolve
// ra IP công khai lúc kiểm tra, đổi sang IP nội bộ lúc thực sự kết nối) --
// cần resolve-once-connect-to-resolved-IP để chặn triệt để, phức tạp hơn
// nhiều so với rủi ro thực tế ở quy mô hiện tại (demo, chưa có tenant thật
// thù địch). Chặn được lớp tấn công phổ biến nhất: trỏ thẳng vào hostname/IP
// nội bộ.
public final class SsrfGuard {
    private SsrfGuard() {
    }

    public static void assertPublicHttpUrl(String rawUrl) {
        URI uri;
        try {
            uri = URI.create(rawUrl);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "URL không hợp lệ: " + rawUrl);
        }

        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Chỉ chấp nhận URL http/https, nhận được: " + scheme);
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "URL thiếu host: " + rawUrl);
        }

        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không phân giải được host: " + host);
        }

        for (InetAddress address : addresses) {
            if (address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
                    || address.isAnyLocalAddress() || address.isMulticastAddress()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "URL trỏ vào địa chỉ mạng nội bộ, không được phép: " + host + " -> " + address.getHostAddress());
            }
        }
    }
}
