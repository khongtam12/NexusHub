package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.FacebookApiClient;
import iuh.fit.channelservice.dto.facebook.FacebookUserProfile;
import iuh.fit.channelservice.exception.FacebookApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FacebookProfileCacheTest {

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> values;
    @Mock
    private FacebookApiClient facebookApiClient;

    @Test
    void getOrFetch_returnsAvatarOnlyProfileAndCachesIt() {
        FacebookProfileCache cache = new FacebookProfileCache(redis, facebookApiClient);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("facebook:profile:page-1:psid-1")).thenReturn(null);
        FacebookUserProfile profile = FacebookUserProfile.builder().id("psid-1")
                .profilePic("https://example.test/avatar.jpg").build();
        when(facebookApiClient.getUserProfile("token", "psid-1")).thenReturn(profile);

        assertThat(cache.getOrFetch("token", "page-1", "psid-1")).isSameAs(profile);
        verify(values).set(eq("facebook:profile:page-1:psid-1"), any(String.class), any(Duration.class));
    }

    @Test
    void getOrFetch_skipsGraphApiWhenFailureCacheIsPresent() {
        FacebookProfileCache cache = new FacebookProfileCache(redis, facebookApiClient);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("facebook:profile:page-1:psid-1")).thenReturn("unavailable");

        assertThat(cache.getOrFetch("token", "page-1", "psid-1")).isNull();
        verify(facebookApiClient, never()).getUserProfile("token", "psid-1");
    }

    @Test
    void getOrFetch_cachesFailureBrieflyThenPreservesTheOriginalError() {
        FacebookProfileCache cache = new FacebookProfileCache(redis, facebookApiClient);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("facebook:profile:page-1:psid-1")).thenReturn(null);
        when(facebookApiClient.getUserProfile("token", "psid-1"))
                .thenThrow(new FacebookApiException("invalid token", 190));

        assertThatThrownBy(() -> cache.getOrFetch("token", "page-1", "psid-1"))
                .isInstanceOf(FacebookApiException.class)
                .hasMessage("invalid token");
        verify(values).set(eq("facebook:profile:page-1:psid-1"), eq("unavailable"), any(Duration.class));
    }
}
