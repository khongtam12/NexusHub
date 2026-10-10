package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.FacebookApiClient;
import iuh.fit.channelservice.dto.facebook.FacebookUserProfile;
import iuh.fit.channelservice.exception.FacebookApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

@Service
@RequiredArgsConstructor
@Slf4j
public class FacebookProfileCache {
    private static final String UNAVAILABLE_VALUE = "unavailable";

    private final StringRedisTemplate redis;
    private final FacebookApiClient facebookApiClient;
    @Value("${facebook.profile-cache.ttl-seconds:86400}") private long ttlSeconds;
    @Value("${facebook.profile-cache.failure-ttl-seconds:300}") private long failureTtlSeconds;

    public FacebookUserProfile getOrFetch(String token, String pageId, String psid) {
        String key = "facebook:profile:" + part(pageId) + ":" + part(psid);
        try {
            String cachedValue = redis.opsForValue().get(key);
            if (UNAVAILABLE_VALUE.equals(cachedValue)) {
                log.debug("Skipping Facebook profile request while the short failure cache is active pageId={} psid={}",
                        pageId, psid);
                return null;
            }
            FacebookUserProfile cached = decode(cachedValue);
            if (cached != null) return cached;
        } catch (Exception ex) {
            log.debug("Facebook profile cache read failed pageId={} psid={}: {}", pageId, psid, ex.getMessage());
        }

        try {
            FacebookUserProfile profile = facebookApiClient.getUserProfile(token, psid);
            if (hasProfileData(profile)) {
                cache(key, encode(profile), ttlSeconds, pageId, psid);
                return profile;
            }
            cacheUnavailable(key, pageId, psid, "Facebook returned no usable profile fields");
            return null;
        } catch (FacebookApiException ex) {
            cacheUnavailable(key, pageId, psid, "Facebook API error " + ex.getErrorCode());
            throw ex;
        } catch (RuntimeException ex) {
            cacheUnavailable(key, pageId, psid, "unexpected profile lookup error");
            throw ex;
        }
    }

    private boolean hasProfileData(FacebookUserProfile profile) {
        return profile != null && ((profile.displayName() != null && !profile.displayName().isBlank())
                || (profile.getProfilePic() != null && !profile.getProfilePic().isBlank()));
    }

    private void cacheUnavailable(String key, String pageId, String psid, String reason) {
        cache(key, UNAVAILABLE_VALUE, failureTtlSeconds, pageId, psid);
        log.debug("Cached unavailable Facebook profile pageId={} psid={} reason={}", pageId, psid, reason);
    }

    private void cache(String key, String value, long seconds, String pageId, String psid) {
        try {
            redis.opsForValue().set(key, value, Duration.ofSeconds(Math.max(1, seconds)));
        } catch (Exception ex) {
            log.debug("Facebook profile cache write failed pageId={} psid={}: {}", pageId, psid, ex.getMessage());
        }
    }

    private String encode(FacebookUserProfile p) {
        return e(p.getId()) + "." + e(p.getFirstName()) + "." + e(p.getLastName()) + "." + e(p.getName()) + "." + e(p.getProfilePic());
    }
    private FacebookUserProfile decode(String value) {
        if (value == null || value.isBlank()) return null;
        String[] f = value.split("\\.", -1); if (f.length != 5) return null;
        return FacebookUserProfile.builder().id(d(f[0])).firstName(d(f[1])).lastName(d(f[2])).name(d(f[3])).profilePic(d(f[4])).build();
    }
    private String e(String v) { return Base64.getUrlEncoder().withoutPadding().encodeToString((v == null ? "" : v).getBytes(StandardCharsets.UTF_8)); }
    private String d(String v) { String out = new String(Base64.getUrlDecoder().decode(v), StandardCharsets.UTF_8); return out.isBlank() ? null : out; }
    private String part(String v) { return v == null ? "unknown" : v.replaceAll("[^a-zA-Z0-9_-]", "_"); }
}
