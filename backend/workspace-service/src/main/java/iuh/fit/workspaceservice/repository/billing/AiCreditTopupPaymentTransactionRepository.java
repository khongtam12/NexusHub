package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.AiCreditTopupPaymentTransaction;
import iuh.fit.workspaceservice.model.billing.PaymentProviderType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AiCreditTopupPaymentTransactionRepository extends JpaRepository<AiCreditTopupPaymentTransaction, String> {

    List<AiCreditTopupPaymentTransaction> findByTopupOrderIdOrderByReceivedAtDesc(String topupOrderId);

    Optional<AiCreditTopupPaymentTransaction> findByProviderAndProviderTransactionId(
            PaymentProviderType provider,
            String providerTransactionId);
}

