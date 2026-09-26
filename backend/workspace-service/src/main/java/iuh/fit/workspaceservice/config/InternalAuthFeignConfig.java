package iuh.fit.workspaceservice.config;

import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

public class InternalAuthFeignConfig {

    @Bean
    public RequestInterceptor internalSecretInterceptor(
            @Value("${internal.admin.shared-secret}") String sharedSecret) {
        return template -> template.header("X-Internal-Secret", sharedSecret);
    }
}
