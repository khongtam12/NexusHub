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
 *
 * Cổng chỉ định tường minh, KHÔNG dùng constructor rỗng: constructor rỗng mặc định localhost:6379
 * và bỏ qua application-test.properties, nên khi Docker Desktop chạy thì Redis thật nhận lệnh và
 * TenantCacheEvictorTest thất bại — test đó khẳng định phải có log cảnh báo khi xoá cache lỗi,
 * tức nó cần Redis KHÔNG với tới được.
 */
@TestConfiguration
public class RedisTestConfig {

    private static final String UNREACHABLE_HOST = "localhost";
    private static final int UNREACHABLE_PORT = 59996;

    @Bean
    public StringRedisTemplate stringRedisTemplate() {
        LettuceConnectionFactory factory = new LettuceConnectionFactory(UNREACHABLE_HOST, UNREACHABLE_PORT);
        factory.afterPropertiesSet();
        return new StringRedisTemplate(factory);
    }
}
