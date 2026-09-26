package iuh.fit.identityservice.util;

import java.util.Locale;

/**
 * Hai email chỉ khác kiểu chữ là cùng một tài khoản (cách các nhà cung cấp email xử lý). Chỉ xử lý
 * kiểu chữ và khoảng trắng hai đầu: không xử lý bí danh Gmail (dấu chấm, +tag) hay Unicode.
 */
public final class EmailNormalizer {

    private EmailNormalizer() {
    }

    public static String normalize(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
