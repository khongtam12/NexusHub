package iuh.fit.knowledgeservice.service.media;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class MediaLimits {

    private final long maxImageBytes;
    private final int maxImagesPerCrawlPage;
    private final int maxImagesPerPdf;
    private final Set<String> allowedImageContentTypes;

    public MediaLimits(
            @Value("${app.media.max-image-bytes:5242880}") long maxImageBytes,
            @Value("${app.media.max-images-per-crawl-page:30}") int maxImagesPerCrawlPage,
            @Value("${app.media.max-images-per-pdf:100}") int maxImagesPerPdf,
            @Value("#{'${app.media.allowed-image-content-types:image/png,image/jpeg,image/gif,image/webp}'"
                    + ".split(',')}") List<String> allowedImageContentTypes) {
        this.maxImageBytes = maxImageBytes;
        this.maxImagesPerCrawlPage = maxImagesPerCrawlPage;
        this.maxImagesPerPdf = maxImagesPerPdf;
        this.allowedImageContentTypes = allowedImageContentTypes.stream()
                .map(type -> type.trim().toLowerCase(Locale.ROOT))
                .filter(type -> !type.isBlank())
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean isAllowedImageContentType(String contentType) {
        if (contentType == null) {
            return false;
        }
        return allowedImageContentTypes.contains(contentType.trim().toLowerCase(Locale.ROOT));
    }

    public long getMaxImageBytes() {
        return maxImageBytes;
    }

    public int getMaxImagesPerCrawlPage() {
        return maxImagesPerCrawlPage;
    }

    public int getMaxImagesPerPdf() {
        return maxImagesPerPdf;
    }
}
