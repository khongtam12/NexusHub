package iuh.fit.identityservice.util;

import iuh.fit.identityservice.dto.response.AuthenticationResponse;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

public class CookieUtil {

    // Access token: 15 phút
    private static final long ACCESS_TOKEN_MAX_AGE = 15 * 60;

    // Refresh token: 7 ngày
    private static final long REFRESH_TOKEN_MAX_AGE = 7 * 24 * 60 * 60;

    /**
     * Ghi access_token và refresh_token vào HttpOnly Cookie.
     */
    public static void setAuthCookies(HttpServletResponse response, AuthenticationResponse authRes) {
        ResponseCookie accessCookie = ResponseCookie.from("access_token", authRes.getToken())
                .httpOnly(true)
                .secure(false) // false để hoạt động trên HTTP localhost (dev)
                .sameSite("Lax") // Lax cho phép gửi cookie cross-site trong same-origin
                .path("/")
                .maxAge(ACCESS_TOKEN_MAX_AGE)
                .build();

        ResponseCookie refreshCookie = ResponseCookie.from("refresh_token", authRes.getRefreshToken())
                .httpOnly(true)
                .secure(false) // false để hoạt động trên HTTP localhost (dev)
                .sameSite("Lax")
                .path("/api/v1/auth") // Thu hẹp path — chỉ gửi tới /auth/refresh & /auth/logout
                .maxAge(REFRESH_TOKEN_MAX_AGE)
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, accessCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
    }

    /**
     * Xóa access_token và refresh_token khỏi trình duyệt bằng cách set maxAge=0.
     */
    public static void clearAuthCookies(HttpServletResponse response) {
        ResponseCookie accessCookie = ResponseCookie.from("access_token", "")
                .httpOnly(true)
                .secure(false)
                .sameSite("Lax")
                .path("/")
                .maxAge(0)
                .build();

        ResponseCookie refreshCookie = ResponseCookie.from("refresh_token", "")
                .httpOnly(true)
                .secure(false)
                .sameSite("Lax")
                .path("/api/v1/auth") // Phải khớp path khi set cookie, nếu không browser không xóa được
                .maxAge(0)
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, accessCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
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
