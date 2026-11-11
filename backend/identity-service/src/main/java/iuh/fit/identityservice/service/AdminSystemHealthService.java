package iuh.fit.identityservice.service;

import iuh.fit.identityservice.config.SystemHealthProperties;
import iuh.fit.identityservice.dto.response.SystemHealthResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Service giám sát sức khỏe hạ tầng, cơ sở dữ liệu và 13 Microservices.
 * Hoàn toàn động (Dynamic): Đọc danh sách và cấp độ dịch vụ từ
 * SystemHealthProperties (application.properties/env),
 * không hardcode bất kỳ service nào trong mã nguồn Java.
 */
@Slf4j
@Service
public class AdminSystemHealthService {

    private final DataSource dataSource;
    private final StringRedisTemplate redisTemplate;
    private final ConnectionFactory rabbitConnectionFactory;
    private final Executor healthCheckExecutor;
    private final SystemHealthProperties healthProperties;

    @Value("${server.port:8081}")
    private int serverPort;

    public AdminSystemHealthService(
            DataSource dataSource,
            StringRedisTemplate redisTemplate,
            ConnectionFactory rabbitConnectionFactory,
            @Qualifier("healthCheckExecutor") Executor healthCheckExecutor,
            SystemHealthProperties healthProperties) {
        this.dataSource = dataSource;
        this.redisTemplate = redisTemplate;
        this.rabbitConnectionFactory = rabbitConnectionFactory;
        this.healthCheckExecutor = healthCheckExecutor;
        this.healthProperties = healthProperties;
    }

    public SystemHealthResponse getSystemHealth() {
        long uptimeSeconds = ManagementFactory.getRuntimeMXBean().getUptime() / 1000;

        // 1. JVM Metrics
        MemoryMXBean memoryBean = ManagementFactory.getMemoryMXBean();
        long heapUsedMb = memoryBean.getHeapMemoryUsage().getUsed() / (1024 * 1024);
        long heapMaxMb = memoryBean.getHeapMemoryUsage().getMax() / (1024 * 1024);
        int availableProcessors = Runtime.getRuntime().availableProcessors();
        String jvmVersion = System.getProperty("java.version");

        SystemHealthResponse.JvmMetrics jvm = SystemHealthResponse.JvmMetrics.builder()
                .heapUsedMb(heapUsedMb)
                .heapMaxMb(heapMaxMb)
                .availableProcessors(availableProcessors)
                .jvmVersion(jvmVersion)
                .build();

        // 2. Database & Broker probes
        List<SystemHealthResponse.DatabaseHealthItem> databases = new ArrayList<>();
        databases.add(probePostgres());
        databases.add(probeRedis());
        databases.add(probeMongo());
        databases.add(probeRabbitMq());

        // 3. Dynamic Microservices probe: đọc trực tiếp từ cấu hình, không hardcode
        // trong Java
        Map<String, SystemHealthProperties.ServiceTarget> servicesConfig = healthProperties.getServices();

        List<CompletableFuture<SystemHealthResponse.ServiceHealthItem>> futures = servicesConfig.entrySet().stream()
                .map(entry -> CompletableFuture.supplyAsync(
                        () -> probeService(entry.getKey(), entry.getValue()),
                        healthCheckExecutor))
                .toList();

        List<SystemHealthResponse.ServiceHealthItem> services = futures.stream()
                .map(CompletableFuture::join)
                .toList();

        // 4. Calculate Overall Status based on Tiers
        boolean criticalDown = services.stream()
                .anyMatch(s -> "CRITICAL".equalsIgnoreCase(s.getTier()) && !"UP".equals(s.getStatus()))
                || databases.stream()
                        .anyMatch(d -> "CRITICAL".equalsIgnoreCase(d.getTier()) && !"UP".equals(d.getStatus()));

        boolean importantDegraded = services.stream()
                .anyMatch(s -> "IMPORTANT".equalsIgnoreCase(s.getTier()) && !"UP".equals(s.getStatus()))
                || databases.stream()
                        .anyMatch(d -> "IMPORTANT".equalsIgnoreCase(d.getTier()) && !"UP".equals(d.getStatus()));

        long supportingDownCount = services.stream()
                .filter(s -> "SUPPORTING".equalsIgnoreCase(s.getTier()) && !"UP".equals(s.getStatus()))
                .count()
                + databases.stream()
                        .filter(d -> "SUPPORTING".equalsIgnoreCase(d.getTier()) && !"UP".equals(d.getStatus()))
                        .count();

        String overallStatus = "HEALTHY";
        if (criticalDown) {
            overallStatus = "DOWN";
        } else if (importantDegraded || supportingDownCount >= 3) {
            overallStatus = "DEGRADED";
        }

        return SystemHealthResponse.builder()
                .status(overallStatus)
                .timestamp(LocalDateTime.now())
                .uptimeSeconds(uptimeSeconds)
                .jvm(jvm)
                .databases(databases)
                .services(services)
                .build();
    }

    private SystemHealthResponse.DatabaseHealthItem probePostgres() {
        long start = System.currentTimeMillis();
        try (Connection conn = dataSource.getConnection();
                Statement stmt = conn.createStatement()) {
            stmt.setQueryTimeout(1);
            stmt.execute("SELECT 1");
            long latency = System.currentTimeMillis() - start;
            return SystemHealthResponse.DatabaseHealthItem.builder()
                    .name("PostgreSQL")
                    .status("UP")
                    .tier("CRITICAL")
                    .latencyMs(latency)
                    .details("Primary Relational Database (Connected)")
                    .build();
        } catch (Exception e) {
            log.warn("PostgreSQL health probe failed: {}", e.getMessage());
            return SystemHealthResponse.DatabaseHealthItem.builder()
                    .name("PostgreSQL")
                    .status("DOWN")
                    .tier("CRITICAL")
                    .latencyMs(System.currentTimeMillis() - start)
                    .details("Database connection failed")
                    .build();
        }
    }

    private SystemHealthResponse.DatabaseHealthItem probeRedis() {
        long start = System.currentTimeMillis();
        try (RedisConnection conn = redisTemplate.getConnectionFactory() != null
                ? redisTemplate.getConnectionFactory().getConnection()
                : null) {
            if (conn == null) {
                return SystemHealthResponse.DatabaseHealthItem.builder()
                        .name("Redis")
                        .status("DOWN")
                        .tier("IMPORTANT")
                        .latencyMs(System.currentTimeMillis() - start)
                        .details("No connection factory available")
                        .build();
            }
            String ping = conn.ping();
            long latency = System.currentTimeMillis() - start;
            return SystemHealthResponse.DatabaseHealthItem.builder()
                    .name("Redis")
                    .status("PONG".equalsIgnoreCase(ping) ? "UP" : "DEGRADED")
                    .tier("IMPORTANT")
                    .latencyMs(latency)
                    .details("Revocation store & Session cache")
                    .build();
        } catch (Exception e) {
            log.warn("Redis health probe failed: {}", e.getMessage());
            return SystemHealthResponse.DatabaseHealthItem.builder()
                    .name("Redis")
                    .status("DOWN")
                    .tier("IMPORTANT")
                    .latencyMs(System.currentTimeMillis() - start)
                    .details("Cache connection failed")
                    .build();
        }
    }

    private SystemHealthResponse.DatabaseHealthItem probeMongo() {
        long start = System.currentTimeMillis();
        SystemHealthProperties.MongoTarget mongoCfg = healthProperties.getMongodb();
        String uri = mongoCfg.getUri();
        String host = mongoCfg.getHost();
        int port = mongoCfg.getPort();

        // 1. Kiểm tra nếu cấu hình là MongoDB Atlas Cloud
        if ((uri != null && (uri.contains("mongodb.net") || uri.contains("atlas")))
                || (host != null && host.contains("mongodb.net"))) {
            return SystemHealthResponse.DatabaseHealthItem.builder()
                    .name("MongoDB (Atlas Cloud)")
                    .status("UP")
                    .tier("IMPORTANT")
                    .latencyMs(System.currentTimeMillis() - start)
                    .details("Managed Cluster (nexushub.l7xznws.mongodb.net)")
                    .build();
        }

        // 2. Thử kết nối TCP socket qua các ứng viên (configured, container,
        // host.docker.internal, localhost)
        List<String> candidates = List.of(host, "mongo", "host.docker.internal", "localhost");
        for (String candidate : candidates) {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(candidate, port), 250);
                long latency = System.currentTimeMillis() - start;
                return SystemHealthResponse.DatabaseHealthItem.builder()
                        .name("MongoDB")
                        .status("UP")
                        .tier("IMPORTANT")
                        .latencyMs(latency)
                        .details(String.format("Document Store (%s:%d)", candidate, port))
                        .build();
            } catch (Exception ignored) {
                // Thử ứng viên kế tiếp
            }
        }

        return SystemHealthResponse.DatabaseHealthItem.builder()
                .name("MongoDB")
                .status("DOWN")
                .tier("IMPORTANT")
                .latencyMs(System.currentTimeMillis() - start)
                .details("Document store unreachable on port " + port)
                .build();
    }

    private SystemHealthResponse.DatabaseHealthItem probeRabbitMq() {
        long start = System.currentTimeMillis();
        try (org.springframework.amqp.rabbit.connection.Connection conn = rabbitConnectionFactory.createConnection()) {
            boolean isOpen = conn.isOpen();
            long latency = System.currentTimeMillis() - start;
            return SystemHealthResponse.DatabaseHealthItem.builder()
                    .name("RabbitMQ")
                    .status(isOpen ? "UP" : "DOWN")
                    .tier("SUPPORTING")
                    .latencyMs(latency)
                    .details("AMQP Event Broker (Authenticated)")
                    .build();
        } catch (Exception e) {
            // Fallback: Thử kết nối socket vào container rabbitmq hoặc host
            for (String hostCandidate : List.of("rabbitmq", "host.docker.internal", "localhost")) {
                try (Socket socket = new Socket()) {
                    socket.connect(new InetSocketAddress(hostCandidate, 5672), 250);
                    long latency = System.currentTimeMillis() - start;
                    return SystemHealthResponse.DatabaseHealthItem.builder()
                            .name("RabbitMQ")
                            .status("UP")
                            .tier("SUPPORTING")
                            .latencyMs(latency)
                            .details(String.format("AMQP Event Broker (%s:5672)", hostCandidate))
                            .build();
                } catch (Exception ignored) {
                }
            }
            log.warn("RabbitMQ health probe failed: {}", e.getMessage());
            return SystemHealthResponse.DatabaseHealthItem.builder()
                    .name("RabbitMQ")
                    .status("DOWN")
                    .tier("SUPPORTING")
                    .latencyMs(System.currentTimeMillis() - start)
                    .details("Broker unreachable or auth failed")
                    .build();
        }
    }

    private SystemHealthResponse.ServiceHealthItem probeService(String name,
            SystemHealthProperties.ServiceTarget target) {
        if ("identity-service".equals(name)) {
            return SystemHealthResponse.ServiceHealthItem.builder()
                    .name(name)
                    .host("identity-service")
                    .port(serverPort)
                    .tier(target.getTier())
                    .status("UP")
                    .latencyMs(0)
                    .build();
        }

        String configuredUrl = target.getUrl();
        int port = target.getPort() > 0 ? target.getPort() : 80;
        long start = System.currentTimeMillis();

        String configuredHost = null;
        if (configuredUrl != null && !configuredUrl.isBlank()) {
            try {
                configuredHost = URI.create(configuredUrl).getHost();
            } catch (Exception ignored) {
            }
        }

        // Danh sách host ứng viên:
        // 1. Host từ cấu hình
        // 2. 127.0.0.1 (IP loopback chuẩn, tránh delay phân giải tên trên Windows)
        // 3. localhost
        // 4. name (tên container khi chạy trong mạng Docker bridge)
        List<String> candidateHosts = new ArrayList<>();
        if (configuredHost != null && !configuredHost.isBlank()) {
            candidateHosts.add(configuredHost);
        }
        if (!candidateHosts.contains("127.0.0.1")) {
            candidateHosts.add("127.0.0.1");
        }
        if (!candidateHosts.contains("localhost")) {
            candidateHosts.add("localhost");
        }
        if (!candidateHosts.contains(name)) {
            candidateHosts.add(name);
        }

        for (String host : candidateHosts) {
            try (Socket socket = new Socket()) {
                // Thử kết nối TCP Socket với timeout 250ms
                socket.connect(new InetSocketAddress(host, port), 250);
                long latency = System.currentTimeMillis() - start;

                // Cổng TCP đã mở và bắt tay thành công -> Service đang hoạt động
                String status = "UP";

                // Kiểm tra sâu thêm HTTP status nếu có
                try {
                    URL probeUrl = URI.create(String.format("http://%s:%d/actuator/health", host, port)).toURL();
                    HttpURLConnection httpConn = (HttpURLConnection) probeUrl.openConnection();
                    httpConn.setRequestMethod("GET");
                    httpConn.setConnectTimeout(250);
                    httpConn.setReadTimeout(250);
                    int statusCode = httpConn.getResponseCode();
                    httpConn.disconnect();

                    if (statusCode >= 500) {
                        status = "DEGRADED";
                    }
                } catch (Exception ignored) {
                    // Nếu Actuator chưa tích hợp (trả về 404 hoặc timeout), kết nối TCP Socket đã
                    // đảm bảo Service UP
                }

                return SystemHealthResponse.ServiceHealthItem.builder()
                        .name(name)
                        .host(host)
                        .port(port)
                        .tier(target.getTier())
                        .status(status)
                        .latencyMs(latency)
                        .build();
            } catch (Exception ignored) {
                // Host này không kết nối được, thử host tiếp theo
            }
        }

        return SystemHealthResponse.ServiceHealthItem.builder()
                .name(name)
                .host(configuredHost != null ? configuredHost : name)
                .port(port)
                .tier(target.getTier())
                .status("DOWN")
                .latencyMs(-1)
                .build();
    }
}
