package iuh.fit.channelservice.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import iuh.fit.channelservice.dto.instagram.InstagramAccountProfile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;

@Component
public class InstagramProfileCache {

    private final Cache<String, Optional<InstagramAccountProfile>> successCache;
    private final Cache<String, Boolean> failureCache;

    public InstagramProfileCache(
            @Value("${instagram.profile-cache.ttl-seconds:86400}") long ttlSeconds,
            @Value("${instagram.profile-cache.failure-ttl-seconds:300}") long failureTtlSeconds) {
        this.successCache = Caffeine.newBuilder()
                .maximumSize(20_000)
                .expireAfterWrite(Duration.ofSeconds(Math.max(60, ttlSeconds)))
                .build();
        this.failureCache = Caffeine.newBuilder()
                .maximumSize(20_000)
                .expireAfterWrite(Duration.ofSeconds(Math.max(30, failureTtlSeconds)))
                .build();
    }

    public InstagramAccountProfile getOrLoad(String channelId, String igsid, Supplier<InstagramAccountProfile> loader) {
        String key = channelId + ":" + igsid;
        Optional<InstagramAccountProfile> cached = successCache.getIfPresent(key);
        if (cached != null) {
            return cached.orElse(null);
        }
        if (Boolean.TRUE.equals(failureCache.getIfPresent(key))) {
            return null;
        }
        try {
            InstagramAccountProfile loaded = loader.get();
            successCache.put(key, Optional.ofNullable(loaded));
            return loaded;
        } catch (RuntimeException ex) {
            failureCache.put(key, Boolean.TRUE);
            throw ex;
        }
    }
}

