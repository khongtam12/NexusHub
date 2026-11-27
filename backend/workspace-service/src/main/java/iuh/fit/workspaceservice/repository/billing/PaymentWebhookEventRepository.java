package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.PaymentProviderType;
import iuh.fit.workspaceservice.model.billing.PaymentWebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PaymentWebhookEventRepository extends JpaRepository<PaymentWebhookEvent, String> {
    Optional<PaymentWebhookEvent> findByProviderAndProviderEventId(
            PaymentProviderType provider, String providerEventId);
}
