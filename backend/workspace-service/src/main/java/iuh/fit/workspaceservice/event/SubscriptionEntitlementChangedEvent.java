package iuh.fit.workspaceservice.event;

import java.time.Instant;

/**
 * Published after a subscription mutation so downstream entitlement caches can
 * be evicted.
 */
public record SubscriptionEntitlementChangedEvent(String tenantId, Instant occurredAt) {
}
