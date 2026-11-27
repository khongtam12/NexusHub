package iuh.fit.workspaceservice.service.billing.payment;

import iuh.fit.workspaceservice.model.billing.PaymentProviderType;

public interface PaymentProvider {
    PaymentProviderType type();
    CheckoutResult createCheckout(CheckoutCommand command);
}
