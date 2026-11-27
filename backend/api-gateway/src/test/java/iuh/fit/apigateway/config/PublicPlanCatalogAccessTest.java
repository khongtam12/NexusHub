package iuh.fit.apigateway.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PublicPlanCatalogAccessTest {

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
    void anonymousGetPlanCatalogIsPermitted() {
        HttpStatus status = HttpStatus.valueOf(webTestClient.get()
                .uri("/api/v1/subscription/plans")
                .exchange()
                .returnResult(Void.class)
                .getStatus()
                .value());

        assertThat(status).isNotIn(HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN);
    }

    @Test
    void anonymousMutatingPlanCatalogRemainsProtected() {
        HttpStatus status = HttpStatus.valueOf(webTestClient.post()
                .uri("/api/v1/subscription/plans")
                .exchange()
                .returnResult(Void.class)
                .getStatus()
                .value());

        assertThat(status).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}

