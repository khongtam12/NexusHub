package iuh.fit.knowledgeservice.service;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.Date;

/**
 * Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md, D1) -- ký
 * JWT (RS256) để xác thực LÀ GitHub App (không phải 1 installation cụ thể).
 * JWT này chỉ dùng để đổi lấy installation access token
 * ({@code POST /app/installations/{id}/access_tokens}, xem
 * {@code GithubConnectionService} -- P2/P3), KHÔNG dùng trực tiếp gọi API
 * repo.
 *
 * <p><b>{@code GITHUB_APP_PRIVATE_KEY} PHẢI ở định dạng PKCS#8</b>
 * ({@code -----BEGIN PRIVATE KEY-----}), không phải PKCS#1 cổ điển
 * ({@code -----BEGIN RSA PRIVATE KEY-----}) mà GitHub tải về mặc định lúc
 * tạo App. Chuyển đổi 1 lần lúc setup (P0), KHÔNG có cách nào tự động hoá an
 * toàn trong code (parse PKCS#1 thủ công là tự viết lại ASN.1 DER, rủi ro
 * cao hơn lợi ích):
 * <pre>openssl pkcs8 -topk8 -nocrypt -in downloaded-key.pem -out app-key-pkcs8.pem</pre>
 */
@Slf4j
@Component
public class GithubAppAuth {

    /** GitHub giới hạn tối đa 10 phút -- lùi 1 phút cho chắc, tránh lệch giờ giữa 2 máy. */
    private static final long JWT_LIFETIME_SECONDS = 9 * 60;

    // Package-private (không phải private) -- test gọi thẳng, không cần
    // dựng Spring context chỉ để set 2 giá trị cấu hình.
    @Value("${app.github.app-id:}")
    String appId;

    @Value("${app.github.app-private-key:}")
    String privateKeyPem;

    public String signAppJwt() {
        if (appId == null || appId.isBlank()) {
            throw new IllegalStateException("GITHUB_APP_ID chưa cấu hình");
        }
        PrivateKey privateKey = loadPrivateKey();
        Date now = new Date();
        Date expiry = new Date(now.getTime() + JWT_LIFETIME_SECONDS * 1000);

        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(appId)
                .issueTime(now)
                .expirationTime(expiry)
                .build();

        SignedJWT signedJWT = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        try {
            signedJWT.sign(new RSASSASigner(privateKey));
        } catch (JOSEException e) {
            throw new IllegalStateException("Ký JWT cho GitHub App thất bại", e);
        }
        return signedJWT.serialize();
    }

    private PrivateKey loadPrivateKey() {
        if (privateKeyPem == null || privateKeyPem.isBlank()) {
            throw new IllegalStateException("GITHUB_APP_PRIVATE_KEY chưa cấu hình");
        }
        if (privateKeyPem.contains("BEGIN RSA PRIVATE KEY")) {
            throw new IllegalStateException(
                    "GITHUB_APP_PRIVATE_KEY đang ở định dạng PKCS#1 (\"BEGIN RSA PRIVATE KEY\") -- chuyển sang"
                            + " PKCS#8 bằng: openssl pkcs8 -topk8 -nocrypt -in <file> -out <file-pkcs8>");
        }
        String normalized = privateKeyPem
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        try {
            byte[] decoded = Base64.getDecoder().decode(normalized);
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            PrivateKey key = keyFactory.generatePrivate(new PKCS8EncodedKeySpec(decoded));
            if (!(key instanceof RSAPrivateKey)) {
                throw new IllegalStateException("GITHUB_APP_PRIVATE_KEY không phải khoá RSA");
            }
            return key;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("GITHUB_APP_PRIVATE_KEY không đọc được (phải là PEM PKCS#8 hợp lệ)", e);
        }
    }
}
