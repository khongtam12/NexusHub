package iuh.fit.knowledgeservice.controller;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BotUserAgentTest {

    private static MockHttpServletRequest request(String userAgent) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (userAgent != null) {
            request.addHeader("User-Agent", userAgent);
        }
        return request;
    }

    @Test
    void regularBrowserIsNotABot() {
        assertFalse(BotUserAgent.matches(request(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36")));
    }

    @Test
    void renderingCrawlerIsABot() {
        assertTrue(BotUserAgent.matches(request(
                "Mozilla/5.0 (Linux; Android 6.0.1) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)")));
    }

    @Test
    void headlessBrowserIsABot() {
        assertTrue(BotUserAgent.matches(request(
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) HeadlessChrome/131.0 Safari/537.36")));
    }

    @Test
    void linkPreviewFetcherIsABot() {
        assertTrue(BotUserAgent.matches(request("facebookexternalhit/1.1")));
    }

    @Test
    void missingOrBlankUserAgentIsTreatedAsABot() {
        assertTrue(BotUserAgent.matches(request(null)));
        assertTrue(BotUserAgent.matches(request("  ")));
    }
}
