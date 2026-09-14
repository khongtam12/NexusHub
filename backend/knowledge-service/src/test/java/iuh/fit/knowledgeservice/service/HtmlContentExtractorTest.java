package iuh.fit.knowledgeservice.service;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
        Document doc = parse("help-center-widgets.html", "https://help.example.com/reset-password");
        String markdown = HtmlContentExtractor.toMarkdown(doc);

        assertFalse(markdown.toLowerCase().contains("table of contents"),
                "widget mục lục không nằm trong nav/footer nên phải lọc theo text:\n" + markdown);
        assertFalse(markdown.toLowerCase().contains("did this answer your question"),
                "widget hỏi phản hồi cuối bài không được lẫn vào nội dung:\n" + markdown);

        assertTrue(markdown.contains("# Cách đổi mật khẩu"));
        assertTrue(markdown.contains("Nhập mật khẩu cũ"));
    }

    @Test
    void images_plainImgBecomesMarkdownImageWithAbsoluteUrl() throws IOException {
        Document doc = parse("images.html", "https://blog.example.com/post");
        String markdown = HtmlContentExtractor.extract(doc).markdown();

        assertTrue(markdown.contains("![Màn hình bước 1](https://blog.example.com/img/step1.png)"),
                "img thường phải ra markdown ảnh với URL tuyệt đối:\n" + markdown);
    }

    @Test
    void images_lazyLoadPrefersDataSrcOverPlaceholderSrc() throws IOException {
        Document doc = parse("images.html", "https://blog.example.com/post");
        String markdown = HtmlContentExtractor.extract(doc).markdown();

        assertTrue(markdown.contains("![Màn hình bước 2](https://blog.example.com/img/step2.png)"),
                "phải ưu tiên data-src, không lấy src placeholder:\n" + markdown);
        assertFalse(markdown.contains("placeholder.gif"), "không được lẫn URL placeholder:\n" + markdown);
    }

    @Test
    void images_imgInsideFigureIsKept() throws IOException {
        Document doc = parse("images.html", "https://blog.example.com/post");
        String markdown = HtmlContentExtractor.extract(doc).markdown();

        assertTrue(markdown.contains("![Bước 3](https://cdn.example.com/step3.jpg)"),
                "ảnh trong <figure> phải được giữ, URL tuyệt đối để nguyên:\n" + markdown);
    }

    @Test
    void images_missingAltBecomesEmptyAltText() throws IOException {
        Document doc = parse("images.html", "https://blog.example.com/post");
        String markdown = HtmlContentExtractor.extract(doc).markdown();

        assertTrue(markdown.contains("![](https://blog.example.com/img/step4.png)"),
                "img không có alt phải ra alt rỗng, không phải lỗi:\n" + markdown);
    }

    @Test
    void images_srcsetUsesFirstCandidate() throws IOException {
        Document doc = parse("images.html", "https://blog.example.com/post");
        String markdown = HtmlContentExtractor.extract(doc).markdown();

        assertTrue(markdown.contains("![Bước 5](https://blog.example.com/img/step5-320.png)"),
                "srcset phải lấy ứng viên đầu tiên:\n" + markdown);
        assertFalse(markdown.contains("step5-640"));
    }

    @Test
    void images_extractResultListsAllImageUrlsInOrder() throws IOException {
        Document doc = parse("images.html", "https://blog.example.com/post");
        List<String> imageUrls = HtmlContentExtractor.extract(doc).imageUrls();

        assertEquals(List.of(
                "https://blog.example.com/img/step1.png",
                "https://blog.example.com/img/step2.png",
                "https://cdn.example.com/step3.jpg",
                "https://blog.example.com/img/step4.png",
                "https://blog.example.com/img/step5-320.png",
                "https://blog.example.com/img/step6.png"
        ), imageUrls);
    }

    @Test
    void images_imgWrappedInLinkWithNoOwnTextIsKept() throws IOException {
        Document doc = parse("images.html", "https://blog.example.com/post");
        String markdown = HtmlContentExtractor.extract(doc).markdown();

        assertTrue(markdown.contains("![Bước 6](https://blog.example.com/img/step6.png)"),
                "ảnh bọc trong <a> không chữ vẫn phải được giữ:\n" + markdown);
        assertFalse(markdown.contains("step6-full.png"),
                "phải lấy src của <img>, không phải href của <a> bọc ngoài:\n" + markdown);
    }

    @Test
    void videos_youtubeIframe_becomesVideoFence() throws IOException {
        Document doc = parse("videos.html", "https://blog.example.com/post");
        String markdown = HtmlContentExtractor.extract(doc).markdown();

        assertTrue(markdown.contains("```video\nyoutube:dQw4w9WgXcQ\n```"),
                "iframe YouTube phải sinh khối fence video:\n" + markdown);
    }

    @Test
    void videos_adIframeFromUnknownDomain_disappearsFromMarkdown() throws IOException {
        Document doc = parse("videos.html", "https://blog.example.com/post");
        String markdown = HtmlContentExtractor.extract(doc).markdown();

        assertFalse(markdown.contains("ads.evil.com"), "iframe domain lạ phải biến mất hoàn toàn:\n" + markdown);
        assertFalse(markdown.contains("```video\n\n```"), "không được sinh fence rỗng cho iframe bị loại");
    }

    @Test
    void videos_liteYoutubeFacade_dataVideoIdIsCaptured() throws IOException {
        Document doc = parse("videos.html", "https://blog.example.com/post");
        String markdown = HtmlContentExtractor.extract(doc).markdown();

        assertTrue(markdown.contains("```video\nyoutube:9bZkp7q19f0\n```"),
                "facade lite-youtube (data-video-id) phải được nhận diện:\n" + markdown);
    }

    @Test
    void videos_selfHostedVideoTag_isCountedButNotEmbedded() throws IOException {
        Document doc = parse("videos.html", "https://blog.example.com/post");
        HtmlContentExtractor.ExtractResult result = HtmlContentExtractor.extract(doc);

        assertFalse(result.markdown().contains("demo.mp4"),
                "video tự host chưa hỗ trợ, không được xuất hiện trong markdown:\n" + result.markdown());
        assertEquals(1, result.selfHostedVideoCount());
    }

    @Test
    void videos_wistiaIframe_becomesVideoFence() throws IOException {
        Document doc = parse("videos.html", "https://blog.example.com/post");
        String markdown = HtmlContentExtractor.extract(doc).markdown();

        assertTrue(markdown.contains("```video\nwistia:vw0v77a3jn\n```"),
                "iframe Wistia phải sinh khối fence video:\n" + markdown);
    }

    @Test
    void videos_ogVideoMeta_isExtractedForFallbackUse() throws IOException {
        Document doc = parse("videos.html", "https://blog.example.com/post");

        assertEquals("youtube:dQw4w9WgXcQ", HtmlContentExtractor.extractOgVideoEmbed(doc));
    }

    @Test
    void videos_ogVideoMeta_missing_returnsNull() throws IOException {
        Document doc = parse("with-main.html", "https://docs.example.com/api/auth");

        assertNull(HtmlContentExtractor.extractOgVideoEmbed(doc));
    }
}
