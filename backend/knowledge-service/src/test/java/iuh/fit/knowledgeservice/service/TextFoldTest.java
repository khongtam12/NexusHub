package iuh.fit.knowledgeservice.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TextFoldTest {

    @Test
    void stripAccentsKeepsCaseAndHandlesDStroke() {
        assertEquals("Hoan Tien Dang ky", TextFold.stripAccents("Hoàn Tiền Đăng ký"));
        assertEquals("Cuc ky de thuong", TextFold.stripAccents("Cực kỳ dễ thương"));
    }

    @Test
    void foldAlsoLowercases() {
        assertEquals("hoan tien dang ky", TextFold.fold("HOÀN TIỀN ĐĂNG KÝ"));
    }

    @Test
    void unaccentedTextAndSymbolsAreUnchanged() {
        assertEquals("Refund 100% off!", TextFold.stripAccents("Refund 100% off!"));
        assertEquals("ok 👍", TextFold.stripAccents("ok 👍"));
    }

    @Test
    void combiningMarksAreRemoved() {
        String decomposed = java.text.Normalizer.normalize("tiền", java.text.Normalizer.Form.NFD);
        assertEquals("tien", TextFold.stripAccents(decomposed));
    }

    @Test
    void nullStaysNull() {
        assertNull(TextFold.stripAccents(null));
        assertNull(TextFold.fold(null));
    }
}
