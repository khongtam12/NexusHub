package iuh.fit.knowledgeservice.service.crawl;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Giai đoạn D2 (knowledge-w1-master-execution-plan-v1.0.md §D, Xác nhận #2).
// Sai ở đây = crawler đi vòng vô tận trên cùng 1 trang, hoặc tệ hơn: cùng 1
// trang bị coi là 2 external_ref khác nhau -> nhân đôi content.
class UrlNormalizerTest {

    @Test
    void trackingParamsFragmentAndTrailingSlashCollapseToSameForm() {
        // Đúng ca đề bài yêu cầu.
        String a = UrlNormalizer.normalize("https://A.com/x/?utm_source=b#top").orElseThrow();
        String b = UrlNormalizer.normalize("https://a.com/x").orElseThrow();
        assertEquals(b, a, "cùng 1 trang phải ra cùng 1 dạng chuẩn");
    }

    @Test
    void keepsNonTrackingQueryParams() {
        String url = UrlNormalizer.normalize("https://a.com/search?q=hoa+don&utm_medium=cpc&page=2").orElseThrow();
        assertTrue(url.contains("q=hoa+don"), url);
        assertTrue(url.contains("page=2"), url);
        assertFalse(url.contains("utm_medium"), url);
    }

    @Test
    void dropsAllKnownTrackingParamsButKeepsPathAndQueryOrder() {
        String url = UrlNormalizer.normalize("https://a.com/p?a=1&fbclid=xx&b=2&gclid=yy").orElseThrow();
        assertEquals("https://a.com/p?a=1&b=2", url);
    }

    @Test
    void queryThatIsOnlyTrackingParamsDisappearsEntirely() {
        assertEquals("https://a.com/p", UrlNormalizer.normalize("https://a.com/p?utm_source=x&fbclid=y").orElseThrow());
    }

    @Test
    void rootPathKeepsItsSingleSlash() {
        // Bỏ "/" cuối ở gốc sẽ ra "https://a.com" -- khác về ngữ nghĩa khi
        // ghép URL tương đối, nên phải giữ lại.
        assertEquals("https://a.com/", UrlNormalizer.normalize("https://a.com/").orElseThrow());
    }

    @Test
    void defaultPortIsDroppedButCustomPortIsKept() {
        assertEquals("https://a.com/x", UrlNormalizer.normalize("https://a.com:443/x").orElseThrow());
        assertEquals("http://a.com/x", UrlNormalizer.normalize("http://a.com:80/x").orElseThrow());
        assertEquals("https://a.com:8443/x", UrlNormalizer.normalize("https://a.com:8443/x").orElseThrow());
    }

    @Test
    void rejectsNonHttpSchemesAndGarbage() {
        assertTrue(UrlNormalizer.normalize("mailto:ai@example.com").isEmpty());
        assertTrue(UrlNormalizer.normalize("javascript:alert(1)").isEmpty());
        assertTrue(UrlNormalizer.normalize("ftp://a.com/x").isEmpty());
        assertTrue(UrlNormalizer.normalize("   ").isEmpty());
        assertTrue(UrlNormalizer.normalize(null).isEmpty());
    }

    @Test
    void detectsNonHtmlExtensions() {
        assertFalse(UrlNormalizer.looksLikeHtmlUrl("https://a.com/logo.png"));
        assertFalse(UrlNormalizer.looksLikeHtmlUrl("https://a.com/app.js"));
        assertFalse(UrlNormalizer.looksLikeHtmlUrl("https://a.com/tai-lieu.pdf"));
        assertTrue(UrlNormalizer.looksLikeHtmlUrl("https://a.com/docs/gioi-thieu"));
        assertTrue(UrlNormalizer.looksLikeHtmlUrl("https://a.com/docs/index.html"));
        // Dấu chấm trong thư mục, không phải đuôi file của trang.
        assertTrue(UrlNormalizer.looksLikeHtmlUrl("https://a.com/v1.2/huong-dan"));
    }

    @Test
    void includeExcludePatternsAreSubstringNotRegex() {
        String url = "https://a.com/docs/bat-dau";
        assertTrue(UrlNormalizer.matchesPatterns(url, List.of("/docs/"), List.of()));
        assertFalse(UrlNormalizer.matchesPatterns(url, List.of("/blog/"), List.of()));
        // exclude thắng include khi cả 2 cùng khớp.
        assertFalse(UrlNormalizer.matchesPatterns(url, List.of("/docs/"), List.of("bat-dau")));
        // include rỗng = nhận tất (trừ exclude).
        assertTrue(UrlNormalizer.matchesPatterns(url, List.of(), List.of()));
    }

    @Test
    void hostIsLowercased() {
        assertEquals("docs.example.com", UrlNormalizer.hostOf("https://Docs.Example.COM/x").orElseThrow());
    }
}
