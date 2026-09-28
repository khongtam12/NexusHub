package iuh.fit.workspaceservice.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * @DataJpaTest không tự cấu hình Jackson (chỉ dựng hạ tầng JPA), nhưng TenantService cần
 * ObjectMapper (tools.jackson — Jackson 3, không phải com.fasterxml.jackson) để cache
 * WorkspaceConfigDto vào Redis.
 */
@TestConfiguration
public class JacksonTestConfig {

    @Bean
    public ObjectMapper objectMapper() {
        return JsonMapper.shared();
    }
}
