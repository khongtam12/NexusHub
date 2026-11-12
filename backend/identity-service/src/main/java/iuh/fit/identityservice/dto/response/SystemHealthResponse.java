package iuh.fit.identityservice.dto.response;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class SystemHealthResponse {
    private String status;
    private LocalDateTime timestamp;
    private long uptimeSeconds;
    private JvmMetrics jvm;
    private List<DatabaseHealthItem> databases;
    private List<ServiceHealthItem> services;

    @Data
    @Builder
    public static class JvmMetrics {
        private long heapUsedMb;
        private long heapMaxMb;
        private int availableProcessors;
        private String jvmVersion;
    }

    @Data
    @Builder
    public static class DatabaseHealthItem {
        private String name;
        private String status;
        private long latencyMs;
        private String details;
        private String tier;
    }

    @Data
    @Builder
    public static class ServiceHealthItem {
        private String name;
        private String host;
        private int port;
        private String tier;
        private String status;
        private long latencyMs;
    }
}
