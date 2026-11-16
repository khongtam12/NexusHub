package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.PaymentTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import iuh.fit.workspaceservice.model.billing.PaymentProviderType;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, String> {
    Optional<PaymentTransaction> findFirstByBillingOrderIdOrderByAttemptNumberDesc(String billingOrderId);
    List<PaymentTransaction> findByBillingOrderIdOrderByAttemptNumberDesc(String billingOrderId);
    Optional<PaymentTransaction> findByProviderAndProviderTransactionId(
            PaymentProviderType provider, String providerTransactionId);
}
