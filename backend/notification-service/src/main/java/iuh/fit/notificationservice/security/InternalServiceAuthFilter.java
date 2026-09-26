package iuh.fit.notificationservice.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Xác thực nhánh /internal/** — nơi workspace-service gọi sang để lấy tình trạng mailbox của một
 * tenant cho khu vực quản trị. Bên gọi là service khác, không mang JWT người dùng.
 *
 * Gateway không khai báo route nào trỏ tới /internal/**, nên nhánh này chỉ tới được qua mạng
 * Docker nội bộ; secret dùng chung là lớp phòng thủ thứ hai nếu cấu hình route bị đổi nhầm.
 */
@Slf4j
@Component
public class InternalServiceAuthFilter extends OncePerRequestFilter {

    public static final String INTERNAL_PATH_PREFIX = "/internal/";
    private static final String SECRET_HEADER = "X-Internal-Secret";

    private final byte[] sharedSecret;

    public InternalServiceAuthFilter(@Value("${internal.admin.shared-secret}") String sharedSecret) {
        this.sharedSecret = sharedSecret.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(INTERNAL_PATH_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String provided = request.getHeader(SECRET_HEADER);
        // So sánh thời gian hằng số, không dùng String.equals: tránh rò rỉ độ dài tiền tố trùng.
        if (provided == null
                || !MessageDigest.isEqual(provided.getBytes(StandardCharsets.UTF_8), sharedSecret)) {
            log.warn("Rejected internal request without valid secret: {} {}",
                    request.getMethod(), request.getRequestURI());
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        filterChain.doFilter(request, response);
    }
}
