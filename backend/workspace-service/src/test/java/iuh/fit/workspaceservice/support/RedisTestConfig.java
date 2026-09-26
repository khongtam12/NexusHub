package iuh.fit.workspaceservice.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * @DataJpaTest không tự cấu hình Redis (chỉ dựng hạ tầng JPA), nhưng AdminTenantService cần
 * StringRedisTemplate để xoá cache khi đổi trạng thái tenant (Phase 4). Kết nối Lettuce là lazy
 * (giống mọi nơi khác trong repo) — bean tạo được dù không có Redis thật đang chạy, chỉ lỗi khi
 * có lệnh Redis thật sự chạy.
 */
@TestConfiguration
public class RedisTestConfig {

    @Bean
    public StringRedisTemplate stringRedisTemplate() {
        LettuceConnectionFactory factory = new LettuceConnectionFactory();
        factory.afterPropertiesSet();
        return new StringRedisTemplate(factory);
    }
}
