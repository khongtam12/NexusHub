package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.client.MembershipClient;
import iuh.fit.knowledgeservice.dto.response.TeammateClientResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class TeammateDirectory {
    private static final Logger log = LoggerFactory.getLogger(TeammateDirectory.class);

    private static final Duration TTL = Duration.ofMinutes(5);
    private static final Duration FAILURE_TTL = Duration.ofMinutes(1);
    private static final int FETCH_LIMIT = 200;
    private static final int MAX_TENANTS_CACHED = 500;

    public record Teammate(String name, String avatarUrl) {
    }

    private record CacheEntry(Map<String, Teammate> byUserId, Instant expiresAt) {
        boolean isFresh() {
            return Instant.now().isBefore(expiresAt);
        }
    }

    private final MembershipClient membershipClient;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    public TeammateDirectory(MembershipClient membershipClient) {
        this.membershipClient = membershipClient;
    }

    public Map<String, Teammate> forTenant(String tenantId) {
        CacheEntry cached = cache.get(tenantId);
        if (cached != null && cached.isFresh()) {
            return cached.byUserId();
        }

        Map<String, Teammate> fresh;
        Duration ttl;
        try {
            List<TeammateClientResponse> teammates = membershipClient.getTeammatesByTenant(tenantId, FETCH_LIMIT);
            fresh = index(teammates);
            ttl = TTL;
        } catch (Exception ex) {
            log.warn("Teammate lookup failed for tenant {} -- byline sẽ bị bỏ qua: {}", tenantId, ex.toString());
            fresh = Map.of();
            ttl = FAILURE_TTL;
        }

        evictIfTooLarge();
        cache.put(tenantId, new CacheEntry(fresh, Instant.now().plus(ttl)));
        return fresh;
    }

    private Map<String, Teammate> index(List<TeammateClientResponse> teammates) {
        if (teammates == null || teammates.isEmpty()) {
            return Map.of();
        }
        Map<String, Teammate> byUserId = new HashMap<>();
        for (TeammateClientResponse t : teammates) {
            if (t.getUserId() == null) {
                continue;
            }
            String name = t.getName();
            if (name == null || name.isBlank()) {
                continue;
            }
            byUserId.put(t.getUserId(), new Teammate(name, t.getAvatarUrl()));
        }
        return byUserId;
    }

    private void evictIfTooLarge() {
        if (cache.size() < MAX_TENANTS_CACHED) {
            return;
        }
        cache.entrySet().removeIf(e -> !e.getValue().isFresh());
        if (cache.size() >= MAX_TENANTS_CACHED) {
            cache.clear();
        }
    }
}
