package iuh.fit.knowledgeservice.service.crawl;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Giai đoạn D4 (§4.6 v0.1 mục 1) -- tôn trọng robots.txt là bắt buộc, không
// phải tuỳ chọn. Sai ở đây = crawl vào chỗ site cấm = bị chặn IP.
class RobotsTxtTest {

    private static RobotsTxt parse(String content) {
        return RobotsTxt.parse(content.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void noRobotsFileMeansEverythingAllowed() {
        assertTrue(RobotsTxt.permissive().isAllowed("https://a.com/bat-ky-dau"));
        assertTrue(parse("").isAllowed("https://a.com/x"));
    }

    @Test
    void respectsDisallowForWildcardUserAgent() {
        RobotsTxt robots = parse("""
                User-agent: *
                Disallow: /admin
                Disallow: /private
                """);
        assertFalse(robots.isAllowed("https://a.com/admin"));
        assertFalse(robots.isAllowed("https://a.com/admin/users"));
        assertFalse(robots.isAllowed("https://a.com/private/x"));
        assertTrue(robots.isAllowed("https://a.com/docs"));
    }

    @Test
    void longestMatchWinsSoAllowCanCarveOutOfDisallow() {
        RobotsTxt robots = parse("""
                User-agent: *
                Disallow: /docs
                Allow: /docs/public
                """);
        assertFalse(robots.isAllowed("https://a.com/docs/secret"));
        assertTrue(robots.isAllowed("https://a.com/docs/public/gioi-thieu"));
    }

    @Test
    void rulesOfOtherBotsAreIgnored() {
        RobotsTxt robots = parse("""
                User-agent: EvilBot
                Disallow: /

                User-agent: *
                Disallow: /admin
                """);
        assertTrue(robots.isAllowed("https://a.com/docs"), "luật của EvilBot không áp cho mình");
        assertFalse(robots.isAllowed("https://a.com/admin"));
    }

    @Test
    void rulesNamingOurBotApply() {
        RobotsTxt robots = parse("""
                User-agent: NexusHubBot
                Disallow: /no-bots
                """);
        assertFalse(robots.isAllowed("https://a.com/no-bots/x"));
        assertTrue(robots.isAllowed("https://a.com/docs"));
    }

    @Test
    void supportsWildcardInsidePath() {
        RobotsTxt robots = parse("""
                User-agent: *
                Disallow: /*/print
                """);
        assertFalse(robots.isAllowed("https://a.com/docs/print"));
        assertTrue(robots.isAllowed("https://a.com/docs/xem"));
    }

    @Test
    void collectsSitemapLinesRegardlessOfUserAgentGroup() {
        RobotsTxt robots = parse("""
                Sitemap: https://a.com/sitemap.xml
                User-agent: *
                Disallow: /admin
                Sitemap: https://a.com/sitemap-news.xml
                """);
        assertEquals(2, robots.getSitemaps().size());
        assertTrue(robots.getSitemaps().contains("https://a.com/sitemap.xml"));
    }

    @Test
    void ignoresCommentsAndBlankLines() {
        RobotsTxt robots = parse("""
                # day la comment
                User-agent: *   # cung la comment

                Disallow: /admin
                """);
        assertFalse(robots.isAllowed("https://a.com/admin"));
        assertTrue(robots.isAllowed("https://a.com/x"));
    }
}
