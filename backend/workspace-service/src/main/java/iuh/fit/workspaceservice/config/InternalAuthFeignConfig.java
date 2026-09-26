package iuh.fit.workspaceservice.config;

import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

/**
 * Đính header X-Internal-Secret vào mọi request tới nhánh /internal/admin/** của
 * identity-service. Chỉ dùng cho AdminActorClient/AdminAuditClient — không áp cho các
 * FeignClient khác.
 */
public class InternalAuthFeignConfig {

    @Bean
    public RequestInterceptor internalSecretInterceptor(
            @Value("${internal.admin.shared-secret}") String sharedSecret) {
        return template -> template.header("X-Internal-Secret", sharedSecret);
    }
}
