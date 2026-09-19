package iuh.fit.identityservice.security;

import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import iuh.fit.identityservice.model.enums.SystemRole;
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

/**
 * Lớp phòng thủ thứ hai cho nhánh /api/v1/admin. Gateway đã kiểm tra scope, nhưng
 * identity-service vẫn tự xác thực lại vì các endpoint này khoá được tài khoản và
 * cấp được SUPER_ADMIN — không thể chỉ dựa vào việc request đi đúng đường.
 *
 * Chỉ áp dụng cho nhánh admin; mọi path khác giữ nguyên hành vi cũ.
 */
@Slf4j
@Component
public class AdminAuthenticationFilter extends OncePerRequestFilter {

    public static final String ADMIN_PATH_PREFIX = "/api/v1/admin";
    private static final String ACCESS_TOKEN_COOKIE = "access_token";

    private final String signerKey;

    public AdminAuthenticationFilter(@Value("${jwt.signer-key}") String signerKey) {
        this.signerKey = signerKey;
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

            String scope = claims.getStringClaim("scope");
            if (scope == null) {
                return;
            }

            AdminActor actor = new AdminActor(
                    claims.getStringClaim("userId"),
                    claims.getStringClaim("email"),
                    SystemRole.valueOf(scope));

            SecurityContextHolder.getContext().setAuthentication(new AdminAuthenticationToken(
                    actor, List.of(new SimpleGrantedAuthority("SCOPE_" + scope))));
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
