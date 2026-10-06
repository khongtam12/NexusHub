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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WebSocketAuthTest {

    private static final String SIGNER_KEY =
            "test-signer-key-must-be-at-least-64-bytes-long-for-hs512-algorithm-padding";

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void staffWebSocketWithoutATokenIsRejected() {
        assertThat(statusOf("/ws?userId=someone", null)).isEqualTo(401);
    }

    @Test
    void staffWebSocketWithAValidTokenIsNotRejectedByTheGateway() {
        // message-service không chạy trong test nên upstream lỗi; điều cần khẳng định là
        // gateway KHÔNG chặn ở tầng xác thực.
        assertThat(statusOf("/ws?userId=someone", "USER")).isNotIn(401, 403);
    }

    @Test
    void guestWebSocketStaysPublic() {
        assertThat(statusOf("/ws/guest?userId=guest-1", null)).isNotIn(401, 403);
    }

    @Test
    void guestPathDoesNotOpenTheStaffPath() {
        assertThat(statusOf("/ws/other?userId=x", null)).isEqualTo(401);
    }

    private int statusOf(String path, String scope) {
        WebTestClient.RequestHeadersSpec<?> request = webTestClient.get().uri(path);
        if (scope != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(scope));
        }
        return request.exchange().returnResult(Void.class).getStatus().value();
    }

    private String token(String scope) {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject("ws-probe")
                .issuer("nexushub")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(15, ChronoUnit.MINUTES)))
                .jwtID(UUID.randomUUID().toString())
                .claim("userId", "ws-probe")
                .claim("scope", scope)
                .build();
        try {
            JWSObject jws = new JWSObject(new JWSHeader(JWSAlgorithm.HS512), new Payload(claims.toJSONObject()));
            jws.sign(new MACSigner(SIGNER_KEY.getBytes()));
            return jws.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Không sinh được token test", e);
        }
    }
}
