package iuh.fit.knowledgeservice.client;

import feign.codec.Decoder;
import iuh.fit.knowledgeservice.service.plan.WorkspaceEntitlementsEnvelope;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.cloud.openfeign.FeignClientsConfiguration;
import org.springframework.cloud.openfeign.support.FeignHttpMessageConverters;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "workspace-entitlements-client",
        url = "${workspace.service.base-url:http://localhost:8082}",
        configuration = WorkspaceEntitlementsClient.DecoderConfig.class)
public interface WorkspaceEntitlementsClient {
    @GetMapping("/api/v1/tenant/{tenantId}/subscription/entitlements")
    WorkspaceEntitlementsEnvelope getEntitlements(@PathVariable("tenantId") String tenantId);

    class DecoderConfig {
        @Bean
        Decoder workspaceEntitlementsDecoder(ObjectProvider<FeignHttpMessageConverters> converters) {
            // OpenFeign 5.0.2 publishes its converter list before populating it on first use.
            // Initialize it before the Feign proxy can receive concurrent requests.
            converters.getObject().getConverters();
            return new FeignClientsConfiguration().feignDecoder(converters);
        }
    }
}
