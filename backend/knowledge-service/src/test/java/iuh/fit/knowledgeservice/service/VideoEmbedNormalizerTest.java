package iuh.fit.knowledgeservice.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class VideoEmbedNormalizerTest {

    @Test
    void youtubeWatchUrl_normalizesToProviderId() {
        assertEquals("youtube:dQw4w9WgXcQ",
                VideoEmbedNormalizer.normalize("https://www.youtube.com/watch?v=dQw4w9WgXcQ"));
    }

    @Test
    void youtubeWatchUrl_withExtraQueryParams_stillExtractsId() {
        assertEquals("youtube:dQw4w9WgXcQ",
                VideoEmbedNormalizer.normalize("https://www.youtube.com/watch?list=abc&v=dQw4w9WgXcQ&t=30s"));
    }

    @Test
    void youtuBeShortUrl_normalizesToProviderId() {
        assertEquals("youtube:dQw4w9WgXcQ", VideoEmbedNormalizer.normalize("https://youtu.be/dQw4w9WgXcQ"));
    }

    @Test
    void youtubeEmbedUrl_normalizesToProviderId() {
        assertEquals("youtube:dQw4w9WgXcQ",
                VideoEmbedNormalizer.normalize("https://www.youtube.com/embed/dQw4w9WgXcQ"));
    }

    @Test
    void youtubeNocookieDomain_isRecognized() {
        assertEquals("youtube:dQw4w9WgXcQ",
                VideoEmbedNormalizer.normalize("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ"));
    }

    @Test
    void vimeoUrl_normalizesToProviderId() {
        assertEquals("vimeo:76979871", VideoEmbedNormalizer.normalize("https://vimeo.com/76979871"));
    }

    @Test
    void vimeoPlayerEmbedUrl_normalizesToProviderId() {
        assertEquals("vimeo:76979871", VideoEmbedNormalizer.normalize("https://player.vimeo.com/video/76979871"));
    }

    @Test
    void wistiaEmbedUrl_normalizesToProviderId() {
        assertEquals("wistia:vw0v77a3jn",
                VideoEmbedNormalizer.normalize("https://fast.wistia.net/embed/iframe/vw0v77a3jn"));
    }

    @Test
    void wistiaComDomain_isRecognized() {
        assertEquals("wistia:vw0v77a3jn",
                VideoEmbedNormalizer.normalize("https://fast.wistia.com/embed/iframe/vw0v77a3jn"));
    }

    @Test
    void wistiaUrl_withoutEmbedIframePath_isRejected() {
        assertNull(VideoEmbedNormalizer.normalize("https://fast.wistia.net/medias/vw0v77a3jn"));
    }

    @Test
    void lookalikeDomain_wistiaAsSubdomainOfEvil_isRejected() {
        assertNull(VideoEmbedNormalizer.normalize("https://fast.wistia.net.evil.com/embed/iframe/vw0v77a3jn"));
    }

    @Test
    void lookalikeDomain_subdomainOfEvil_isRejected() {
        assertNull(VideoEmbedNormalizer.normalize("https://evil.com/embed/dQw4w9WgXcQ"));
    }

    @Test
    void lookalikeDomain_youtubeAsSubdomainOfEvil_isRejected() {
        assertNull(VideoEmbedNormalizer.normalize("https://youtube.com.evil.com/embed/dQw4w9WgXcQ"));
    }

    @Test
    void lookalikeDomain_youtubeInPathOfEvil_isRejected() {
        assertNull(VideoEmbedNormalizer.normalize("https://evil.com/youtube.com/watch?v=dQw4w9WgXcQ"));
    }

    @Test
    void nonHttpScheme_isRejected() {
        assertNull(VideoEmbedNormalizer.normalize("javascript:alert(1)"));
    }

    @Test
    void blankOrNull_isRejected() {
        assertNull(VideoEmbedNormalizer.normalize(null));
        assertNull(VideoEmbedNormalizer.normalize(""));
        assertNull(VideoEmbedNormalizer.normalize("   "));
    }

    @Test
    void unrelatedHttpsUrl_isRejected() {
        assertNull(VideoEmbedNormalizer.normalize("https://cdn.example.com/ad-banner.html"));
    }
}
