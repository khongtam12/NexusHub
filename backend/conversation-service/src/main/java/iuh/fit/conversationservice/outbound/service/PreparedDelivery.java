package iuh.fit.conversationservice.outbound.service;

import java.util.function.Supplier;

public record PreparedDelivery(String conversationId, boolean createdConversation, Supplier<DeliveryOutcome> send) {

    public DeliveryOutcome deliver() {
        return send.get();
    }
}
