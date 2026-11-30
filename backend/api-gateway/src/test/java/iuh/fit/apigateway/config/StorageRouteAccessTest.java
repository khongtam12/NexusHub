package iuh.fit.apigateway.config;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class StorageRouteAccessTest {

    private static final String SIGNER_KEY =
            "test-signer-key-must-be-at-least-64-bytes-long-for-hs512-algorithm-padding";

    private static final String USER_ID = "storage-caller-id";

    @Autowired
    private WebTestClient webTestClient;

    @MockBean
    private ReactiveStringRedisTemplate redisTemplate;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        ReactiveValueOperations<String, String> valueOps = mock(ReactiveValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(any())).thenReturn(Mono.empty());
        when(valueOps.set(any(), any(), any(Duration.class))).thenReturn(Mono.just(true));
    }

    @Test
    void clientCannotChooseTheKeyOfAPresignedUpload() {
        assertThat(statusOf(HttpMethod.GET,
                "/api/v1/storage/presigned-url?key=chat/attachments/x.png&contentType=image/png"))
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void clientCannotUseTheDirectUploadEndpoint() {
        assertThat(statusOf(HttpMethod.POST, "/api/v1/storage/upload?folder=x"))
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void clientCannotDeleteObjects() {
        assertThat(statusOf(HttpMethod.DELETE, "/api/v1/storage/delete?key=chat/attachments/x.png"))
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void clientCannotDownloadObjectsByKey() {
        assertThat(statusOf(HttpMethod.GET, "/api/v1/storage/download?key=chat/attachments/x.png"))
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void serverKeyedPresignedUploadIsAllowed() {
        assertThat(statusOf(HttpMethod.GET,
                "/api/v1/storage/presigned-upload?folder=avatars&fileName=me.png&contentType=image/png"))
                .isNotIn(HttpStatus.FORBIDDEN, HttpStatus.UNAUTHORIZED);
    }

    @Test
    void serverKeyedPresignedUploadStillRequiresAuthentication() {
        HttpStatus status = HttpStatus.valueOf(webTestClient.get()
                .uri("/api/v1/storage/presigned-upload?folder=avatars&fileName=me.png&contentType=image/png")
                .exchange()
                .returnResult(Void.class)
                .getStatus()
                .value());

        assertThat(status).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void privatePdfReadIsNotRoutedForWorkspaceUsers() {
        assertThat(statusOf(HttpMethod.GET, "/api/v1/storage/internal/knowledge-pdf?key=knowledges/pdf/tenant-1/file.pdf"))
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(statusOf(HttpMethod.POST, "/api/v1/storage/internal/knowledge-pdf/read-url"))
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void privateChatSignersAreNotRoutedForWorkspaceUsers() {
        for (String action : new String[]{"upload-url", "read-url"}) {
            assertThat(statusOf(HttpMethod.POST, "/api/v1/storage/internal/chat-attachments/" + action))
                    .isEqualTo(HttpStatus.NOT_FOUND);
        }
    }

    private HttpStatus statusOf(HttpMethod method, String path) {
        return HttpStatus.valueOf(webTestClient.method(method)
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .header("X-Tenant-Id", "tenant-1")
                .exchange()
                .returnResult(Void.class)
                .getStatus()
                .value());
    }

    private String token() {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(USER_ID)
                .issuer("nexushub")
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plus(15, ChronoUnit.MINUTES)))
                .jwtID(UUID.randomUUID().toString())
                .claim("userId", USER_ID)
                .claim("email", "caller@nexushub.test")
                .claim("scope", "USER")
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
