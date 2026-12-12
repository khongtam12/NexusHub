package iuh.fit.conversationservice.dto.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record SubscriptionEntitlementChangedEvent(String tenantId) {
}

