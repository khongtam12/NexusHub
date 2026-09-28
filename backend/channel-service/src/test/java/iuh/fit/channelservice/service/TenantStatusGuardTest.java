package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.response.TenantStatusResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TenantStatusGuardTest {

    private static final String TENANT_ID = "tenant-1";
    private static final String CACHE_KEY = "tenant:status:" + TENANT_ID;

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;
    @Mock
    private WorkspaceClient workspaceClient;

    private TenantStatusGuard guard;

    private void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        guard = new TenantStatusGuard(redisTemplate, workspaceClient);
    }

    @Test
    void activeTenantFromCacheIsActive() {
        setUp();
        when(valueOperations.get(CACHE_KEY)).thenReturn("ACTIVE");

        assertThat(guard.isTenantActive(TENANT_ID)).isTrue();
        verify(workspaceClient, never()).getTenantStatus(any());
    }

    @Test
    void suspendedTenantFromCacheIsNotActive() {
        setUp();
        when(valueOperations.get(CACHE_KEY)).thenReturn("SUSPENDED");

        assertThat(guard.isTenantActive(TENANT_ID)).isFalse();
    }

    @Test
    void deletingTenantFromCacheIsNotActive() {
        setUp();
        when(valueOperations.get(CACHE_KEY)).thenReturn("DELETING");

        assertThat(guard.isTenantActive(TENANT_ID)).isFalse();
    }

    @Test
    void cacheMissReadsThroughToWorkspaceServiceAndCachesTheResult() {
        setUp();
        when(valueOperations.get(CACHE_KEY)).thenReturn(null);
        when(workspaceClient.getTenantStatus(TENANT_ID)).thenReturn(new TenantStatusResponse("SUSPENDED"));

        assertThat(guard.isTenantActive(TENANT_ID)).isFalse();
        verify(valueOperations).set(eq(CACHE_KEY), eq("SUSPENDED"), eq(Duration.ofSeconds(60)));
    }

    @Test
    void failsOpenWhenWorkspaceServiceIsUnreachable() {
        setUp();
        when(valueOperations.get(CACHE_KEY)).thenReturn(null);
        when(workspaceClient.getTenantStatus(TENANT_ID)).thenThrow(new RuntimeException("connection refused"));

        assertThat(guard.isTenantActive(TENANT_ID)).isTrue();
    }

    @Test
    void failsOpenWhenRedisIsUnreachable() {
        setUp();
        when(valueOperations.get(CACHE_KEY)).thenThrow(new RuntimeException("Redis down"));

        assertThat(guard.isTenantActive(TENANT_ID)).isTrue();
        verify(workspaceClient, never()).getTenantStatus(any());
    }

    @Test
    void failsOpenWhenWorkspaceServiceReturnsAnEmptyStatus() {
        setUp();
        when(valueOperations.get(CACHE_KEY)).thenReturn(null);
        when(workspaceClient.getTenantStatus(TENANT_ID)).thenReturn(new TenantStatusResponse(null));

        assertThat(guard.isTenantActive(TENANT_ID)).isTrue();
    }

    @Test
    void blankTenantIdIsTreatedAsActive() {
        TenantStatusGuard bareGuard = new TenantStatusGuard(redisTemplate, workspaceClient);

        assertThat(bareGuard.isTenantActive(null)).isTrue();
        assertThat(bareGuard.isTenantActive("  ")).isTrue();
        verify(redisTemplate, never()).opsForValue();
    }
}
