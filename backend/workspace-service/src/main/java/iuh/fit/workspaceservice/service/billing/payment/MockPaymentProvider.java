package iuh.fit.workspaceservice.service.billing.payment;

import iuh.fit.workspaceservice.model.billing.PaymentProviderType;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class MockPaymentProvider implements PaymentProvider {
    @Override
    public PaymentProviderType type() {
        return PaymentProviderType.MOCK;
    }

    @Override
    public CheckoutResult createCheckout(CheckoutCommand command) {
        String checkoutId = "mock_checkout_" + UUID.randomUUID();
        return new CheckoutResult(
                checkoutId, null, "mock://checkout/" + command.orderId(),
                null, command.orderNumber(), null, true);
    }
}
