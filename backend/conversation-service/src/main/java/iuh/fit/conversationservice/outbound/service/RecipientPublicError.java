package iuh.fit.conversationservice.outbound.service;

/** Never expose stored provider or database diagnostics through campaign APIs or exports. */
final class RecipientPublicError {
    private RecipientPublicError() {}

    static String message(String diagnostic) {
        return diagnostic == null || diagnostic.isBlank()
                ? null : "Delivery failed. Please check the channel and try again.";
    }
}
