package iuh.fit.storageservice.controller;

import iuh.fit.storageservice.service.S3Service;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.Duration;

/**
 * Avatars and logos must load without a session (the widget logo shows on customers' sites). Until the
 * bucket serves {@code public/*} directly, this endpoint answers with a redirect to a short-lived signed
 * link. Only keys under {@code public/{avatars|brand|widget}/} are accepted.
 */
@RestController
@RequestMapping(PublicAssetController.PREFIX)
public class PublicAssetController {

    static final String PREFIX = "/api/v1/public/assets";

    private final S3Service s3Service;

    public PublicAssetController(S3Service s3Service) {
        this.s3Service = s3Service;
    }

    @GetMapping("/**")
    public ResponseEntity<Void> redirect(HttpServletRequest request) {
        String path = request.getRequestURI();
        String key = path.startsWith(PREFIX + "/") ? path.substring(PREFIX.length() + 1) : "";
        try {
            var read = s3Service.createPublicAssetRead(key);
            // The signed link lives for an hour; let browsers reuse the redirect for a shorter time.
            return ResponseEntity.status(302).location(URI.create(read.url()))
                    .cacheControl(CacheControl.maxAge(Duration.ofMinutes(30)).cachePublic()).build();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }
}
