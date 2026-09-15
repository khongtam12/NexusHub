package iuh.fit.channelservice.util;

public final class SecretMasker {

    private static final String MASK = "***";

    private SecretMasker() {
    }

    public static String mask(String text, String secret) {
        if (text == null || secret == null || secret.isBlank()) {
            return text;
        }
        return text.replace(secret, MASK);
    }
}
