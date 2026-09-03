package iuh.fit.knowledgeservice.service;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.util.Date;

/**
 * Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md, D7) -- ký
 * và xác thực tham số {@code state} của luồng cài đặt GitHub App.
 *
 * <p>Callback GitHub gọi về KHÔNG mang theo header xác thực bình thường
 * ({@code X-Tenant-Id}/{@code X-User-Id}) -- frontend tự gắn lại 2 header đó
 * khi gọi backend hoàn tất (vì đang trong session đã đăng nhập), nhưng
 * KHÔNG có gì chứng minh installation_id nhận được thật sự thuộc về đúng
 * người/đúng tenant đã bấm Connect ban đầu. {@code state} là bằng chứng đó:
 * ký bởi backend, mang {@code tenantId}+{@code userId}, hết hạn ngắn. Thiếu
 * bước này, 1 link giả mạo trỏ thẳng tới trang callback với installation_id
 * tuỳ ý có thể gắn nhầm 1 GitHub App installation của kẻ tấn công vào tenant
 * của nạn nhân đang đăng nhập (khai thác lòng tin của session có sẵn, không
 * phải khai thác GitHub).
 */
@Slf4j
@Component
public class GithubOAuthStateService {

    private static final long STATE_LIFETIME_SECONDS = 10 * 60;

    // Package-private -- cùng lý do với GithubAppAuth (test set thẳng, không
    // cần dựng Spring context).
    @Value("${app.github.oauth-state-secret:}")
    String stateSecret;

    public record StatePayload(String tenantId, String userId) {
    }

    public String issue(String tenantId, String userId) {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .claim("tenantId", tenantId)
                .claim("userId", userId)
                .issueTime(new Date())
                .expirationTime(new Date(System.currentTimeMillis() + STATE_LIFETIME_SECONDS * 1000))
                .build();
        SignedJWT signedJWT = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        try {
            signedJWT.sign(new MACSigner(secretBytes()));
        } catch (JOSEException e) {
            throw new IllegalStateException("Ký state cho GitHub connect thất bại", e);
        }
        return signedJWT.serialize();
    }

    /** @throws ResponseStatusException 400 nếu state thiếu, sai chữ ký, hoặc đã hết hạn. */
    public StatePayload verify(String state) {
        if (state == null || state.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu tham số state");
        }
        SignedJWT signedJWT;
        try {
            signedJWT = SignedJWT.parse(state);
            if (!signedJWT.verify(new MACVerifier(secretBytes()))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "state không hợp lệ");
            }
        } catch (ParseException | JOSEException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "state không đọc được");
        }
        try {
            Date expiry = signedJWT.getJWTClaimsSet().getExpirationTime();
            if (expiry == null || expiry.before(new Date())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "state đã hết hạn -- thử Connect lại");
            }
            String tenantId = signedJWT.getJWTClaimsSet().getStringClaim("tenantId");
            String userId = signedJWT.getJWTClaimsSet().getStringClaim("userId");
            if (tenantId == null || userId == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "state thiếu claim bắt buộc");
            }
            return new StatePayload(tenantId, userId);
        } catch (ParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "state không đọc được");
        }
    }

    private byte[] secretBytes() {
        if (stateSecret == null || stateSecret.isBlank()) {
            throw new IllegalStateException("GITHUB_OAUTH_STATE_SECRET chưa cấu hình");
        }
        byte[] bytes = stateSecret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException(
                    "GITHUB_OAUTH_STATE_SECRET quá ngắn (" + bytes.length + " byte) -- cần tối thiểu 32 byte cho HS256");
        }
        return bytes;
    }
}
