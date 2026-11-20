package iuh.fit.identityservice.util;

import iuh.fit.identityservice.dto.response.AuthenticationResponse;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class CookieUtil {

    // Access token: 15 phút
    private static final long ACCESS_TOKEN_MAX_AGE = 15 * 60;

    // Refresh token: 7 ngày
    private static final long REFRESH_TOKEN_MAX_AGE = 7 * 24 * 60 * 60;

    // Dev mặc định: secure=false, sameSite=Lax, domain trống (host-only cookie).
    // Production: set qua env COOKIE_SECURE / COOKIE_SAME_SITE / COOKIE_DOMAIN — không cần sửa code.
    @Value("${app.cookie.secure:false}")
    private boolean cookieSecure = false;

    @Value("${app.cookie.same-site:Lax}")
    private String cookieSameSite = "Lax";

    @Value("${app.cookie.domain:}")
    private String cookieDomain = "";

    /**
     * Ghi access_token và refresh_token vào HttpOnly Cookie.
     */
    public void setAuthCookies(HttpServletResponse response, AuthenticationResponse authRes) {
        ResponseCookie.ResponseCookieBuilder accessBuilder = ResponseCookie.from("access_token", authRes.getToken())
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/")
                .maxAge(ACCESS_TOKEN_MAX_AGE);
        applyDomain(accessBuilder);

        ResponseCookie.ResponseCookieBuilder refreshBuilder = ResponseCookie.from("refresh_token", authRes.getRefreshToken())
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/api/v1/auth") // Thu hẹp path — chỉ gửi tới /auth/refresh & /auth/logout
                .maxAge(REFRESH_TOKEN_MAX_AGE);
        applyDomain(refreshBuilder);

        response.addHeader(HttpHeaders.SET_COOKIE, accessBuilder.build().toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshBuilder.build().toString());
    }

    /**
     * Xóa access_token và refresh_token khỏi trình duyệt bằng cách set maxAge=0.
     */
    public void clearAuthCookies(HttpServletResponse response) {
        ResponseCookie.ResponseCookieBuilder accessBuilder = ResponseCookie.from("access_token", "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/")
                .maxAge(0);
        applyDomain(accessBuilder);

        ResponseCookie.ResponseCookieBuilder refreshBuilder = ResponseCookie.from("refresh_token", "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/api/v1/auth") // Phải khớp path khi set cookie, nếu không browser không xóa được
                .maxAge(0);
        applyDomain(refreshBuilder);

        response.addHeader(HttpHeaders.SET_COOKIE, accessBuilder.build().toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshBuilder.build().toString());
    }

    private void applyDomain(ResponseCookie.ResponseCookieBuilder builder) {
        if (cookieDomain != null && !cookieDomain.isBlank()) {
            builder.domain(cookieDomain);
        }
    }

    /**
     * Ưu tiên đọc token từ Cookie (web), fallback sang Authorization header
     * (mobile).
     */
    public static String extractToken(String cookieToken, String authHeader) {
        if (cookieToken != null && !cookieToken.isBlank()) {
            return cookieToken;
        }
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7);
        }
        return null;
    }
}
