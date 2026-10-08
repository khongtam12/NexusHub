package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.FacebookApiClient;
import iuh.fit.channelservice.dto.facebook.FacebookUserProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

@Service
@RequiredArgsConstructor
public class FacebookProfileCache {
    private final StringRedisTemplate redis;
    private final FacebookApiClient facebookApiClient;
    @Value("${facebook.profile-cache.ttl-seconds:86400}") private long ttlSeconds;

    public FacebookUserProfile getOrFetch(String token, String pageId, String psid) {
        String key = "facebook:profile:" + part(pageId) + ":" + part(psid);
        try {
            FacebookUserProfile cached = decode(redis.opsForValue().get(key));
            if (cached != null) return cached;
        } catch (Exception ignored) { }
        FacebookUserProfile profile = facebookApiClient.getUserProfile(token, psid);
        if (profile != null) try {
            redis.opsForValue().set(key, encode(profile), Duration.ofSeconds(ttlSeconds));
        } catch (Exception ignored) { }
        return profile;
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
