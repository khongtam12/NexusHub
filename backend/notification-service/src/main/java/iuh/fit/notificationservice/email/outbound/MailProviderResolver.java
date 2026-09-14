package iuh.fit.notificationservice.email.outbound;

public final class MailProviderResolver {

    private MailProviderResolver() {
    }

    public static String resolveOutboundProvider(
            String inboundProvider
    ) {
        if (inboundProvider == null) {
            throw new IllegalArgumentException("Inbound provider is required");
        }

        return switch (inboundProvider.trim().toUpperCase()) {
            case "IMAP" -> "SMTP";
            case "SMTP", "GMAIL", "GMAIL_API", "MICROSOFT_GRAPH", "GRAPH" ->
                    canonicalizeOutboundProvider(inboundProvider);
            default -> throw new IllegalArgumentException(
                    "Unsupported inbound provider: " + inboundProvider
            );
        };
    }

    public static String canonicalizeOutboundProvider(String provider) {
        if (provider == null || provider.isBlank()) {
            throw new IllegalArgumentException("Outbound provider is required");
        }

        return switch (provider.trim().toUpperCase()) {
            case "SMTP" -> "SMTP";
            case "GMAIL", "GMAIL_API" -> "GMAIL_API";
            case "GRAPH", "MICROSOFT_GRAPH" -> "MICROSOFT_GRAPH";
            case "IMAP" -> "SMTP";
            default -> throw new IllegalArgumentException(
                    "Unsupported outbound provider: " + provider
            );
        };
    }
}
