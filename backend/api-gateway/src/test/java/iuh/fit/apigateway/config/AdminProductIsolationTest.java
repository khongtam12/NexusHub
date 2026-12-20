package iuh.fit.apigateway.config;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AdminProductIsolationTest {

    private static final String SIGNER_KEY = "test-signer-key-must-be-at-least-64-bytes-long-for-hs512-algorithm-padding";

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void superAdminIsBlockedFromProductApis() {
        assertForbidden("SUPER_ADMIN", "/api/v1/tenant/user/some-user-id");
        assertForbidden("SUPER_ADMIN", "/api/v1/notifications/unread-count");
        assertForbidden("SUPER_ADMIN", "/api/v1/storage/files");
    }

    @Test
    void supportAdminIsBlockedFromProductApis() {
        assertForbidden("SUPPORT_ADMIN", "/api/v1/tenant/user/some-user-id");
        assertForbidden("SUPPORT_ADMIN", "/api/v1/storage/files");
    }

    @Test
    void platformAdminsAreBlockedFromTenantDataAndPrivateFileReadEndpoints() {
        String[] tenantDataAndPrivateFilePaths = new String[]{
                "/api/v1/knowledge/contents",
                "/api/v1/knowledge/contents/c1/original-file-url",
                "/api/v1/knowledge/contents/c1/original-file",
                "/api/v1/knowledge/contents/c1/attachments/a1/download-url",
                "/api/v1/knowledge/contents/c1/videos/v1/playback-url",
                "/api/v1/messages/by-id/m1/attachment-urls",
                "/api/v1/conversations",
                "/api/v1/contacts"
        };

        for (String role : new String[]{"SUPER_ADMIN", "SUPPORT_ADMIN"}) {
            for (String path : tenantDataAndPrivateFilePaths) {
                assertForbiddenWithTenant(role, "tenant-a", path);
            }
        }
    }

    @Test
    void plainUserIsNotBlockedFromProductApis() {
        // Không khẳng định mã thành công vì service đích không chạy trong test; điều
        // cần
        // khẳng định là request KHÔNG bị chặn ở tầng phân quyền.
        assertNotForbidden("USER", "/api/v1/tenant/user/probe-USER");
    }

    @Test
    void authenticatedUserOnAiUsageDoesNotGetFalse401FromSecurityChainOrder() {
        HttpStatus status = HttpStatus.valueOf(webTestClient.get()
                .uri("/api/v1/fin-ai/usage/summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER"))
                .header("X-Tenant-Id", "tenant-a")
                .exchange()
                .returnResult(Void.class)
                .getStatus()
                .value());
        assertThat(status)
                .as("Authenticated USER must not get false 401 before SecurityContextServerWebExchangeWebFilter")
                .isNotEqualTo(HttpStatus.UNAUTHORIZED);

        assertForbiddenWithTenant("SUPER_ADMIN", "tenant-a", "/api/v1/fin-ai/usage/summary");
        assertForbiddenWithTenant("SUPPORT_ADMIN", "tenant-a", "/api/v1/fin-ai/usage/summary");
    }

    @Test
    void adminAreaStaysReachableForAdmins() {
        assertNotForbidden("SUPER_ADMIN", "/api/v1/admin/users");
        assertNotForbidden("SUPPORT_ADMIN", "/api/v1/admin/users");
        assertNotForbidden("SUPER_ADMIN", "/api/v1/admin/audit-logs");
        assertForbidden("SUPPORT_ADMIN", "/api/v1/admin/audit-logs");
    }

    @Test
    void plainUserIsBlockedFromAdminArea() {
        assertForbidden("USER", "/api/v1/admin/audit-logs");
    }

    @Test
    void supportAdminCanSendAPasswordResetButNotOtherWrites() {
        // Gửi mã đặt lại mật khẩu là thao tác hỗ trợ như buộc đăng xuất; mọi thao tác ghi khác
        // vẫn chỉ dành cho SUPER_ADMIN.
        assertThat(postStatus("SUPPORT_ADMIN", "/api/v1/admin/users/u1/send-password-reset"))
                .isNotEqualTo(HttpStatus.FORBIDDEN);
        assertThat(postStatus("SUPER_ADMIN", "/api/v1/admin/users/u1/send-password-reset"))
                .isNotEqualTo(HttpStatus.FORBIDDEN);
        assertThat(postStatus("USER", "/api/v1/admin/users/u1/send-password-reset"))
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(postStatus("SUPPORT_ADMIN", "/api/v1/admin/users/u1/other-write"))
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void passwordResetEndpointsNeedNoToken() {
        // Người quên mật khẩu không có phiên nào; gateway đòi JWT ở đây là khoá chết luồng.
        for (String path : new String[]{"/api/v1/auth/forgot-password", "/api/v1/auth/reset-password"}) {
            HttpStatus status = HttpStatus.valueOf(webTestClient.post()
                    .uri(path)
                    .exchange()
                    .returnResult(Void.class)
                    .getStatus()
                    .value());
            assertThat(status).as(path).isNotIn(HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN);
        }
    }

    private HttpStatus postStatus(String scope, String path) {
        return HttpStatus.valueOf(webTestClient.post()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(scope))
                .exchange()
                .returnResult(Void.class)
                .getStatus()
                .value());
    }

    private void assertForbidden(String scope, String path) {
        HttpStatus status = statusFor(scope, path);
        assertThat(status)
                .as("scope=%s path=%s phải bị chặn", scope, path)
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    private void assertForbiddenWithTenant(String scope, String tenantId, String path) {
        HttpStatus status = HttpStatus.valueOf(webTestClient.get()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(scope))
                .header("X-Tenant-Id", tenantId)
                .exchange()
                .returnResult(Void.class)
                .getStatus()
                .value());
        assertThat(status)
                .as("scope=%s tenant=%s path=%s phải bị chặn", scope, tenantId, path)
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    private void assertNotForbidden(String scope, String path) {
        HttpStatus status = statusFor(scope, path);
        assertThat(status)
                .as("scope=%s path=%s không được bị chặn ở tầng phân quyền", scope, path)
                .isNotEqualTo(HttpStatus.FORBIDDEN);
    }

    private HttpStatus statusFor(String scope, String path) {
        return HttpStatus.valueOf(webTestClient.get()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(scope))
                .exchange()
                .returnResult(Void.class)
                .getStatus()
                .value());
    }

    private String token(String scope) {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject("probe-" + scope)
                .issuer("nexushub")
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plus(15, ChronoUnit.MINUTES)))
                .jwtID(UUID.randomUUID().toString())
                .claim("userId", "probe-" + scope)
                .claim("email", scope.toLowerCase() + "@nexushub.test")
                .claim("scope", scope)
                .build();
        try {
            JWSObject jwsObject = new JWSObject(
                    new JWSHeader(JWSAlgorithm.HS512), new Payload(claims.toJSONObject()));
            jwsObject.sign(new MACSigner(SIGNER_KEY.getBytes()));
            return jwsObject.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Không sinh được token test", e);
        }
    }
}
