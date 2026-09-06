package iuh.fit.knowledgeservice.service.media;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MediaLimitsTest {

    private final MediaLimits limits = new MediaLimits(5L * 1024 * 1024, 30, 100,
            List.of("image/png", "image/jpeg", "image/gif", "image/webp"));

    @Test
    void allowsKnownImageTypes() {
        assertTrue(limits.isAllowedImageContentType("image/png"));
        assertTrue(limits.isAllowedImageContentType("image/jpeg"));
        assertTrue(limits.isAllowedImageContentType("image/gif"));
        assertTrue(limits.isAllowedImageContentType("image/webp"));
    }

    @Test
    void isCaseInsensitive() {
        assertTrue(limits.isAllowedImageContentType("IMAGE/PNG"));
    }

    @Test
    void rejectsSvg() {
        assertFalse(limits.isAllowedImageContentType("image/svg+xml"));
    }

    @Test
    void rejectsNonImageTypes() {
        assertFalse(limits.isAllowedImageContentType("application/pdf"));
        assertFalse(limits.isAllowedImageContentType(null));
    }

    @Test
    void exposesConfiguredLimits() {
        assertEquals(5L * 1024 * 1024, limits.getMaxImageBytes());
        assertEquals(30, limits.getMaxImagesPerCrawlPage());
        assertEquals(100, limits.getMaxImagesPerPdf());
    }
}
