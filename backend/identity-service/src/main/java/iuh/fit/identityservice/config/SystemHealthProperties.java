package iuh.fit.identityservice.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Cấu hình động danh sách dịch vụ và cơ sở dữ liệu cần giám sát.
 * Cho phép thêm/bớt service hoặc đổi môi trường (Dev, Docker, Staging, K8s)
 * hoàn toàn qua file cấu hình hoặc biến môi trường mà không cần sửa mã nguồn Java.
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "system.health")
public class SystemHealthProperties {

    private Map<String, ServiceTarget> services = new LinkedHashMap<>();
    private MongoTarget mongodb = new MongoTarget();

    @Data
    public static class ServiceTarget {
        private String url;
        private String tier = "SUPPORTING"; // CRITICAL, IMPORTANT, SUPPORTING
        private int port = 80;
    }

    @Data
    public static class MongoTarget {
        private String uri;
        private String host = "localhost";
        private int port = 27017;
    }
}

