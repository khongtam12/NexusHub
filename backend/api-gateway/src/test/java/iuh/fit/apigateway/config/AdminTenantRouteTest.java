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
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AdminTenantRouteTest {

    private static final String SIGNER_KEY = "test-signer-key-must-be-at-least-64-bytes-long-for-hs512-algorithm-padding";

    @Autowired
    private WebTestClient webTestClient;
    @Autowired
    private RouteLocator routeLocator;

    @Test
    void tenantAdminRouteIsDeclaredBeforeTheGenericAdminRoute() {
        List<Route> routes = routeLocator.getRoutes().collectList().block();
        assertThat(routes).isNotNull();

        int tenantsIndex = indexOfRoute(routes, "workspace-service-admin-tenants");
        int genericAdminIndex = indexOfRoute(routes, "identity-service-admin");

        assertThat(tenantsIndex).as("workspace-service-admin-tenants phải tồn tại").isGreaterThanOrEqualTo(0);
        assertThat(genericAdminIndex).as("identity-service-admin phải tồn tại").isGreaterThanOrEqualTo(0);
        assertThat(tenantsIndex).as("route tenants phải đứng trước route admin chung")
                .isLessThan(genericAdminIndex);
    }

    @Test
    void superAdminCanReadAndWriteTenantAdminEndpoints() {
        assertNotForbidden("SUPER_ADMIN", HttpMethod.GET, "/api/v1/admin/tenants/t-1");
        assertNotForbidden("SUPER_ADMIN", HttpMethod.PATCH, "/api/v1/admin/tenants/t-1/status");
    }

    @Test
    void supportAdminCanReadButNotWriteTenantAdminEndpoints() {
        assertNotForbidden("SUPPORT_ADMIN", HttpMethod.GET, "/api/v1/admin/tenants/t-1");
        assertForbidden("SUPPORT_ADMIN", HttpMethod.PATCH, "/api/v1/admin/tenants/t-1/status");
    }

    @Test
    void plainUserIsBlockedFromTenantAdminEndpoints() {
        assertForbidden("USER", HttpMethod.GET, "/api/v1/admin/tenants/t-1");
    }

    @Test
    void genericAdminRouteStillReachesIdentityServiceUsersBranch() {
        assertNotForbidden("SUPER_ADMIN", HttpMethod.GET, "/api/v1/admin/users");
    }

    @Test
    void internalPathIsNotReachableThroughTheGateway() {
        webTestClient.get()
                .uri("/internal/admin/actors/some-user-id")
                .exchange()
                .expectStatus().isUnauthorized();

        webTestClient.get()
                .uri("/internal/admin/actors/some-user-id")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("SUPER_ADMIN"))
                .exchange()
                .expectStatus().isForbidden();
    }

    private int indexOfRoute(List<Route> routes, String routeId) {
        for (int i = 0; i < routes.size(); i++) {
            if (routes.get(i).getId().equals(routeId)) {
                return i;
            }
        }
        return -1;
    }

    private void assertForbidden(String scope, HttpMethod method, String path) {
        assertThat(statusFor(scope, method, path))
                .as("scope=%s method=%s path=%s phải bị chặn", scope, method, path)
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    private void assertNotForbidden(String scope, HttpMethod method, String path) {
        assertThat(statusFor(scope, method, path))
                .as("scope=%s method=%s path=%s không được bị chặn ở tầng phân quyền", scope, method, path)
                .isNotEqualTo(HttpStatus.FORBIDDEN);
    }

    private HttpStatus statusFor(String scope, HttpMethod method, String path) {
        return HttpStatus.valueOf(webTestClient.method(method)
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
