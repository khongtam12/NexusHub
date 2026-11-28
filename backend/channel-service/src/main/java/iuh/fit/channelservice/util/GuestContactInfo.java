package iuh.fit.channelservice.util;

import java.util.regex.Pattern;

public record GuestContactInfo(String email, String phone) {

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");
    private static final Pattern PHONE_CHARS = Pattern.compile("^\\+?[0-9 .\\-()]+$");
    private static final int MAX_EMAIL_LENGTH = 254;

    public static GuestContactInfo parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return new GuestContactInfo(null, null);
        }
        String value = raw.trim();
        if (value.length() <= MAX_EMAIL_LENGTH && EMAIL.matcher(value).matches()) {
            return new GuestContactInfo(value.toLowerCase(), null);
        }
        if (PHONE_CHARS.matcher(value).matches()) {
            String digits = value.replaceAll("\\D", "");
            if (digits.length() >= 8 && digits.length() <= 15) {
                return new GuestContactInfo(null, value.startsWith("+") ? "+" + digits : digits);
            }
        }
        return new GuestContactInfo(null, null);
    }
}
