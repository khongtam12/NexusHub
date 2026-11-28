package iuh.fit.knowledgeservice.service;

import java.text.Normalizer;
import java.util.Locale;

public final class TextFold {
    private TextFold() {
    }

    public static String stripAccents(String value) {
        if (value == null) {
            return null;
        }
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            out.append(stripAccents(value.charAt(i)));
        }
        return out.toString();
    }

    public static String fold(String value) {
        return value == null ? null : stripAccents(value).toLowerCase(Locale.ROOT);
    }

    static String foldChar(char c) {
        return stripAccents(c).toLowerCase(Locale.ROOT);
    }

    private static String stripAccents(char c) {
        if (c == 'đ') {
            return "d";
        }
        if (c == 'Đ') {
            return "D";
        }
        if (c < 0x80) {
            return String.valueOf(c);
        }
        String decomposed = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD);
        StringBuilder base = new StringBuilder(decomposed.length());
        for (int i = 0; i < decomposed.length(); i++) {
            char part = decomposed.charAt(i);
            if (Character.getType(part) != Character.NON_SPACING_MARK) {
                base.append(part);
            }
        }
        return base.toString();
    }
}
