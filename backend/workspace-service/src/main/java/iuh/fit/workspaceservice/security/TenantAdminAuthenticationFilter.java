package iuh.fit.workspaceservice.security;

import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import feign.FeignException;
import iuh.fit.workspaceservice.client.AdminActorClient;
import iuh.fit.workspaceservice.dto.internal.ActorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Date;

/**
 * Lớp xác thực + phân quyền cho nhánh /api/v1/admin/tenants/**. workspace-service không có DB
 * user và không dùng Spring Security ở bất kỳ endpoint nào khác — dùng lại đúng mô hình
 * OncePerRequestFilter mà identity-service đã dùng cho AdminAuthenticationFilter, viết gộp
 * thêm phần phân quyền vào cùng filter vì không có tầng authorizeHttpRequests nào khác trong
 * service này để giao việc đó cho.
 *
 * JWT chỉ được verify chữ ký + hạn tại chỗ (không tra DB, vì không có DB user ở đây). Vai trò
 * thật luôn tra lại qua AdminActorClient — không tin claim "scope" trong token, vì token cũ
 * (sống tới 15 phút) vẫn mang vai trò/trạng thái đã bị thu hồi bên identity-service.
 */
@Slf4j
@Component
public class TenantAdminAuthenticationFilter extends OncePerRequestFilter {

    public static final String ADMIN_TENANT_PATH_PREFIX = "/api/v1/admin/tenants";
    public static final String ADMIN_ACTOR_ATTRIBUTE = "adminActor";
    private static final String ACCESS_TOKEN_COOKIE = "access_token";

    private final String signerKey;
    private final AdminActorClient adminActorClient;

    public TenantAdminAuthenticationFilter(@Value("${jwt.signer-key}") String signerKey,
            AdminActorClient adminActorClient) {
        this.signerKey = signerKey;
        this.adminActorClient = adminActorClient;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(ADMIN_TENANT_PATH_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String token = resolveToken(request);
        AdminActor actor = token == null ? null : resolveActor(token);

        if (actor == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        // Đọc: cả hai vai trò admin. Ghi: chỉ SUPER_ADMIN — cùng quy tắc gateway đã áp
        // (SecurityConfig protectedFilterChain), lặp lại ở đây để phòng thủ theo chiều sâu.
        boolean isRead = "GET".equalsIgnoreCase(request.getMethod());
        boolean authorized = isRead ? actor.isAtLeastSupportAdmin() : actor.isSuperAdmin();
        if (!authorized) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        request.setAttribute(ADMIN_ACTOR_ATTRIBUTE, actor);
        filterChain.doFilter(request, response);
    }

    private AdminActor resolveActor(String token) {
        try {
            SignedJWT signedJWT = SignedJWT.parse(token);
            if (!signedJWT.verify(new MACVerifier(signerKey.getBytes()))) {
                return null;
            }

            JWTClaimsSet claims = signedJWT.getJWTClaimsSet();
            Date expiration = claims.getExpirationTime();
            if (expiration == null || expiration.before(new Date())) {
                return null;
            }

            String userId = claims.getStringClaim("userId");
            if (userId == null) {
                return null;
            }

            // Nguồn sự thật là identity-service, không phải claim "scope" trong token — actor
            // vừa bị khoá/hạ cấp phải mất quyền ngay ở lời gọi kế tiếp, không chờ token hết hạn.
            ActorResponse actorResponse = adminActorClient.getActor(userId).getData();
            if (actorResponse == null) {
                return null;
            }
            return new AdminActor(actorResponse.userId(), actorResponse.email(), actorResponse.systemRole());
        } catch (FeignException.NotFound e) {
            return null;
        } catch (Exception e) {
            log.warn("Rejected tenant-admin token: {}", e.getMessage());
            return null;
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
