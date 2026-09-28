package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.response.TenantStatusResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@RequiredArgsConstructor
@Slf4j
public class TenantStatusGuard {

    private static final String STATUS_CACHE_PREFIX = "tenant:status:";
    private static final Duration STATUS_CACHE_TTL = Duration.ofSeconds(60);
    private static final String ACTIVE = "ACTIVE";

    private final StringRedisTemplate redisTemplate;
    private final WorkspaceClient workspaceClient;

    public boolean isTenantActive(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return true;
        }

        String status = resolveStatus(tenantId);
        return status == null || ACTIVE.equals(status);
    }

    private String resolveStatus(String tenantId) {
        String cacheKey = STATUS_CACHE_PREFIX + tenantId;
        try {
            String cached = redisTemplate.opsForValue().get(cacheKey);
            if (cached != null && !cached.isBlank()) {
                return cached;
            }
        } catch (Exception e) {
            log.warn("Redis read error for key={}: {} (fail-open, không chặn widget)", cacheKey, e.getMessage());
            return null;
        }

        try {
            TenantStatusResponse response = workspaceClient.getTenantStatus(tenantId);
            String status = response != null ? response.status() : null;
            if (status == null || status.isBlank()) {
                return null;
            }
            cacheStatusQuietly(cacheKey, status);
            return status;
        } catch (Exception e) {
            log.warn("Không đọc được trạng thái tenantId={} từ workspace-service (fail-open, không chặn widget): {}",
                    tenantId, e.getMessage());
            return null;
        }
    }

    private void cacheStatusQuietly(String cacheKey, String status) {
        try {
            redisTemplate.opsForValue().set(cacheKey, status, STATUS_CACHE_TTL);
        } catch (Exception e) {
            log.warn("Failed to set Redis cache for key={}: {}", cacheKey, e.getMessage());
        }
    }
}
