package iuh.fit.channelservice.service;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.policy.WebWidgetConfigPolicy;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class WidgetIdentityKeyManagementTest {

    @Test
    void rotateStatusAndRevokeManageKeyWithoutLeakingPlaintextOnStatus() {
        TenantChannelRepository repo = mock(TenantChannelRepository.class);
        TenantChannel channel = TenantChannel.builder()
                .id("ch-1")
                .tenantId("tenant-a")
                .channelType(ChannelType.WEB_WIDGET)
                .displayName("Main Widget")
                .config(new HashMap<>())
                .isActive(true)
                .build();
        when(repo.findById("ch-1")).thenReturn(Optional.of(channel));
        when(repo.save(any(TenantChannel.class))).thenAnswer(inv -> inv.getArgument(0));

        WidgetOrderIdentity service = new WidgetOrderIdentity(
                null,
                new MockEnvironment(),
                "visitor-secret-value-at-least-32-chars",
                repo);

        // Initially disabled
        WidgetOrderIdentity.IdentityKeyStatus initial = service.getIdentityKeyStatus("tenant-a", "ch-1");
        assertFalse(initial.enabled());
        assertNull(initial.signingKey());

        // Rotate generates a 43-char base64url HS256 key and returns it once
        WidgetOrderIdentity.IdentityKeyStatus rotated = service.rotateIdentityKey("tenant-a", "ch-1");
        assertTrue(rotated.enabled());
        assertNotNull(rotated.signingKey());
        assertEquals(43, rotated.signingKey().length());
        assertTrue(rotated.keyHint().startsWith("••••"));
        assertNotNull(rotated.rotatedAt());

        // Subsequent GET status must NOT leak plaintext signingKey
        WidgetOrderIdentity.IdentityKeyStatus status = service.getIdentityKeyStatus("tenant-a", "ch-1");
        assertTrue(status.enabled());
        assertNull(status.signingKey());
        assertEquals(rotated.keyHint(), status.keyHint());

        // resolveSigningKey reads DB key first
        assertEquals(rotated.signingKey(), service.resolveSigningKey("tenant-a", "ch-1"));

        // Cross-tenant access is rejected with 404
        assertThrows(ResponseStatusException.class, () -> service.getIdentityKeyStatus("tenant-b", "ch-1"));

        // Revoke removes key
        service.revokeIdentityKey("tenant-a", "ch-1");
        assertFalse(service.getIdentityKeyStatus("tenant-a", "ch-1").enabled());
        assertNull(service.resolveSigningKey("tenant-a", "ch-1"));
    }

    @Test
    void webWidgetPolicyMarksSigningKeyAsSecretSystemOnlyAndHidden() {
        WebWidgetConfigPolicy policy = new WebWidgetConfigPolicy();
        assertEquals(ChannelType.WEB_WIDGET, policy.type());
        assertTrue(policy.secretKeys().contains(WebWidgetConfigPolicy.CONFIG_IDENTITY_SIGNING_KEY));
        assertTrue(policy.systemOnlyKeys().contains(WebWidgetConfigPolicy.CONFIG_IDENTITY_SIGNING_KEY));
        assertTrue(policy.hiddenKeys().contains(WebWidgetConfigPolicy.CONFIG_IDENTITY_SIGNING_KEY));
    }
}
