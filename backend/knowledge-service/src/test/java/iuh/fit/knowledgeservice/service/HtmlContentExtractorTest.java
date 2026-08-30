package iuh.fit.knowledgeservice.service;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Giai đoạn B (knowledge-w1-master-execution-plan-v1.0.md §B, Xác nhận #1).
// 3 fixture dưới src/test/resources/html-fixtures/ ứng đúng 3 ca đề bài yêu
// cầu: có <main>, chỉ có <body>, có <nav>+<footer> dày.
class HtmlContentExtractorTest {

    private static Document parse(String fixtureName, String baseUri) throws IOException {
        try (InputStream in = HtmlContentExtractorTest.class
                .getResourceAsStream("/html-fixtures/" + fixtureName)) {
            return Jsoup.parse(in, StandardCharsets.UTF_8.name(), baseUri);
        }
    }

    @Test
    void withMain_extractsOnlyMainContent_notNavOrFooter() throws IOException {
        Document doc = parse("with-main.html", "https://docs.example.com/api/auth");
        String markdown = HtmlContentExtractor.toMarkdown(doc);

        // Có dòng trống -- điều kiện tiên quyết để chunker (ai-service, Giai
        // đoạn A) chạy đúng nhánh chính thay vì rơi vào _split_oversized.
        assertTrue(markdown.contains("\n\n"), "phải có dòng trống ngăn cách đoạn:\n" + markdown);

        assertFalse(markdown.contains("Trang chủ"), "không được lẫn text của <nav>:\n" + markdown);
        assertFalse(markdown.contains("Điều khoản dịch vụ"), "không được lẫn text của <footer>:\n" + markdown);

        assertTrue(markdown.contains("Hướng dẫn xác thực API"));
        assertTrue(markdown.contains("Mã lỗi thường gặp"));
    }

    @Test
    void withMain_convertsHeadingsListsAndCodeBlock() throws IOException {
        Document doc = parse("with-main.html", "https://docs.example.com/api/auth");
        String markdown = HtmlContentExtractor.toMarkdown(doc);

        assertTrue(markdown.contains("# Hướng dẫn xác thực API"), "h1 phải thành '# ...':\n" + markdown);
        assertTrue(markdown.contains("## Mã lỗi thường gặp"), "h2 phải thành '## ...':\n" + markdown);
        assertTrue(markdown.contains("- 400 - Request sai định dạng"), "li phải thành '- ...':\n" + markdown);
        assertTrue(markdown.contains("```"), "pre/code phải thành khối rào backtick:\n" + markdown);
        assertTrue(markdown.contains("Authorization: Bearer"), "nội dung code phải còn nguyên:\n" + markdown);
    }

    @Test
    void withMain_convertsTableRowsKeepingCellText() throws IOException {
        Document doc = parse("with-main.html", "https://docs.example.com/api/auth");
        String markdown = HtmlContentExtractor.toMarkdown(doc);

        assertTrue(markdown.contains("| 400 | Request sai |"), "hàng bảng phải giữ text từng ô:\n" + markdown);
        assertTrue(markdown.contains("| 401 | Chưa xác thực |"));
    }

    @Test
    void withMain_relativeLinkBecomesAbsoluteUrl() throws IOException {
        Document doc = parse("with-main.html", "https://docs.example.com/api/auth");
        String markdown = HtmlContentExtractor.toMarkdown(doc);

        assertTrue(
                markdown.contains("[trang quản lý key](https://docs.example.com/docs/x)"),
                "link tương đối /docs/x phải ra tuyệt đối, đúng abs:href theo baseUri:\n" + markdown
        );
    }

    @Test
    void bodyOnly_fallsBackToBodyAndKeepsMixedInlineTextAroundLink() throws IOException {
        // Không có <main>/<article>/[role=main]/#content/.content/.markdown-body
        // -- phải fallback về <body>, và div bọc text-lẫn-<a> không được mất
        // phần text tự do nằm ngoài thẻ <a>.
        Document doc = parse("body-only.html", "https://shop.example.com/policy");
        String markdown = HtmlContentExtractor.toMarkdown(doc);

        assertTrue(markdown.contains("\n\n"));
        assertTrue(markdown.contains("# Chính sách đổi trả"));
        assertTrue(markdown.contains("Sản phẩm phải còn nguyên tem"), "text tự do quanh <a> không được mất:\n" + markdown);
        assertTrue(markdown.contains("[trang chính sách](https://shop.example.com/policy/return)"));
        assertTrue(markdown.contains("hoá đơn đi kèm"), "text sau <a> cũng không được mất:\n" + markdown);
    }

    @Test
    void navFooterHeavy_fallsBackToBodyButStripsNavAsideAndFooter() throws IOException {
        Document doc = parse("nav-footer-heavy.html", "https://flowdesk.example.com/pricing");
        String markdown = HtmlContentExtractor.toMarkdown(doc);

        assertFalse(markdown.contains("Tính năng"), "text của <nav> phải bị loại:\n" + markdown);
        assertFalse(markdown.contains("bản tin hàng tuần"), "text của <aside> phải bị loại:\n" + markdown);
        assertFalse(markdown.contains("Hotline"), "text của <footer> phải bị loại:\n" + markdown);
        assertFalse(markdown.contains("Sitemap"));

        assertTrue(markdown.contains("# Bảng giá gói dịch vụ FlowDesk"));
        assertTrue(markdown.contains("490.000đ"));
    }

    @Test
    void helpCenterWidgets_stripsTocAndFeedbackBoilerplateButKeepsRealContent() throws IOException {
        // Widget mục lục/hỏi phản hồi nằm trong <div> trần ngay bên trong
        // <main>, không bọc bởi nav/aside/footer -- JUNK_SELECTOR (theo tag)
        // không bắt được, phải nhờ BOILERPLATE_EXACT (theo text nguyên khối).
        Document doc = parse("help-center-widgets.html", "https://help.example.com/reset-password");
        String markdown = HtmlContentExtractor.toMarkdown(doc);

        assertFalse(markdown.toLowerCase().contains("table of contents"),
                "widget mục lục không nằm trong nav/footer nên phải lọc theo text:\n" + markdown);
        assertFalse(markdown.toLowerCase().contains("did this answer your question"),
                "widget hỏi phản hồi cuối bài không được lẫn vào nội dung:\n" + markdown);

        assertTrue(markdown.contains("# Cách đổi mật khẩu"));
        assertTrue(markdown.contains("Nhập mật khẩu cũ"));
    }
}
