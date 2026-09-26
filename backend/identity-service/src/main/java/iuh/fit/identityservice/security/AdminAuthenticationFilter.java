package iuh.fit.identityservice.security;

import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Date;
import java.util.List;
import java.util.Optional;

/**
 * Lớp phòng thủ thứ hai cho nhánh /api/v1/admin. Gateway đã kiểm tra scope, nhưng
 * identity-service vẫn tự xác thực lại vì các endpoint này khoá được tài khoản và
 * cấp được SUPER_ADMIN — không thể chỉ dựa vào việc request đi đúng đường.
 *
 * Trạng thái và vai trò được TRA LẠI TỪ DB, không tin claim trong token. Nếu chỉ tin
 * token thì một SUPER_ADMIN vừa bị khoá vẫn dùng access token cũ (sống tới 15 phút) để
 * tạo tài khoản SUPER_ADMIN mới, duy trì quyền vĩnh viễn bất chấp đã bị thu hồi — đã
 * xác nhận lỗ hổng này bằng hệ thống thật trước khi vá. Lưu lượng vào nhánh admin rất
 * thấp nên tra DB mỗi request chấp nhận được, khác với API sản phẩm.
 *
 * Chỉ áp dụng cho nhánh admin; mọi path khác giữ nguyên hành vi cũ.
 */
@Slf4j
@Component
public class AdminAuthenticationFilter extends OncePerRequestFilter {

    public static final String ADMIN_PATH_PREFIX = "/api/v1/admin";
    private static final String ACCESS_TOKEN_COOKIE = "access_token";

    private final String signerKey;
    private final UserRepository userRepository;

    public AdminAuthenticationFilter(@Value("${jwt.signer-key}") String signerKey,
            UserRepository userRepository) {
        this.signerKey = signerKey;
        this.userRepository = userRepository;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(ADMIN_PATH_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String token = resolveToken(request);
        if (token != null) {
            authenticate(token);
        }
        filterChain.doFilter(request, response);
    }

    private void authenticate(String token) {
        try {
            SignedJWT signedJWT = SignedJWT.parse(token);
            if (!signedJWT.verify(new MACVerifier(signerKey.getBytes()))) {
                return;
            }

            JWTClaimsSet claims = signedJWT.getJWTClaimsSet();
            Date expiration = claims.getExpirationTime();
            if (expiration == null || expiration.before(new Date())) {
                return;
            }

            String userId = claims.getStringClaim("userId");
            if (userId == null) {
                return;
            }

            Optional<User> found = userRepository.findById(userId);
            if (found.isEmpty()) {
                return;
            }

            User user = found.get();
            if (user.getStatus() != UserStatus.ACTIVE) {
                // Tài khoản bị khoá coi như token vô hiệu, kể cả khi chữ ký và hạn còn
                // đúng — không set Authentication để rơi về ẩn danh (401), không phải
                // "xác thực nhưng thiếu quyền" (403), đúng với "khoá = mất quyền truy cập".
                return;
            }

            // Vai trò lấy từ DB, không lấy từ claim trong token — token cũ vẫn mang vai
            // trò cũ tới 15 phút sau khi bị hạ cấp. Set authority cho MỌI vai trò (kể cả
            // USER) để tầng phân quyền ở SecurityConfig tự quyết định 403 khi không đủ
            // quyền, giữ đúng ngữ nghĩa "đã xác thực nhưng không đủ quyền".
            SystemRole role = user.getSystemRole();
            AdminActor actor = new AdminActor(user.getId(), user.getEmail(), role);

            SecurityContextHolder.getContext().setAuthentication(new AdminAuthenticationToken(
                    actor, List.of(new SimpleGrantedAuthority("SCOPE_" + role.name()))));
        } catch (Exception e) {
            log.debug("Rejected admin token: {}", e.getMessage());
        }
    }

    private String resolveToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7);
        }

        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (ACCESS_TOKEN_COOKIE.equals(cookie.getName()) && !cookie.getValue().isBlank()) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }
}
