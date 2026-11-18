package iuh.fit.knowledgeservice.controller;

import jakarta.servlet.http.HttpServletRequest;

/** IP của khách cho rate limit các API công khai. */
final class ClientIp {
    private ClientIp() {
    }

    /**
     * Lấy phần tử <b>cuối</b> của X-Forwarded-For: api-gateway nối IP thật của kết nối vào cuối
     * header, còn các phần tử phía trước do client tự gửi nên giả mạo được.
     * Không có header (gọi thẳng service) thì dùng địa chỉ kết nối.
     */
    static String of(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String[] parts = forwarded.split(",");
            String last = parts[parts.length - 1].trim();
            if (!last.isEmpty()) {
                return last;
            }
        }
        return request.getRemoteAddr();
    }
}
