package iuh.fit.knowledgeservice.service.plan;

import feign.Client;
import feign.Response;
import iuh.fit.knowledgeservice.client.WorkspaceEntitlementsClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.ClientHttpMessageConvertersCustomizer;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringJUnitConfig(WorkspaceEntitlementsFeignTest.Config.class)
@TestPropertySource(properties = "workspace.service.base-url=http://workspace-service:8082")
class WorkspaceEntitlementsFeignTest {
    @Autowired WorkspaceEntitlementsClient workspace;

    @Test
    void readsWorkspaceResponseIncludingApiEnvelopeMetadata() {
        var entitlements = workspace.getEntitlements("tenant-1").data();

        assertThat(entitlements.planCode()).isEqualTo("ESSENTIAL");
        assertThat(entitlements.features()).containsEntry("KNOWLEDGE_BASE", true);
        assertThat(entitlements.quotas()).containsEntry("MAX_KB_SIZE_MB",
                new WorkspaceEntitlements.QuotaValue(100L, false));
    }

    @Test
    void unreadableSuccessfulResponseDoesNotGrantKnowledgeAccess() {
        var guard = new PlanEntitlementGuard(workspace);

        assertThatThrownBy(() -> guard.requireFeature("malformed", "KNOWLEDGE_BASE"))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode().value()).isEqualTo(503);
                    assertThat(exception.getReason()).contains("could not read successful workspace-service response");
                });
    }

    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration({FeignAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class,
            JacksonAutoConfiguration.class})
    @EnableFeignClients(clients = WorkspaceEntitlementsClient.class)
    static class Config {
        private final AtomicBoolean convertersInitialized = new AtomicBoolean();

        @Bean
        ClientHttpMessageConvertersCustomizer recordConverterInitialization() {
            return builder -> convertersInitialized.set(true);
        }

        @Bean
        Client workspaceTransport() {
            return (request, options) -> {
                assertThat(convertersInitialized).as("converters initialized before the first HTTP call").isTrue();
                return Response.builder().request(request).status(200)
                    .headers(Map.of("Content-Type", List.of("application/json")))
                    .body(request.url().contains("/malformed/") ? "{\"data\":" : """
                            {"status":200,"message":"Success","data":{"planCode":"ESSENTIAL",
                            "planVersion":1,"features":{"KNOWLEDGE_BASE":true},
                            "quotas":{"MAX_KB_SIZE_MB":{"limit":100,"unlimited":false}}}}
                            """, StandardCharsets.UTF_8).build();
            };
        }
    }
}
