package iuh.fit.storageservice.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Permanent URL saved for an avatar or logo key.
 * <ul>
 *   <li>{@code PUBLIC_ASSET_BASE_URL} set (for example the bucket URL once it serves {@code public/*}, plan
 *       decision D1): {@code {base}/{key}}.</li>
 *   <li>Otherwise the redirect endpoint behind the API gateway: {@code {WIDGET_API_BASE_URL}/public/assets/{key}}.</li>
 * </ul>
 */
@Component
public class PublicAssetUrls {

    private final String base;

    public PublicAssetUrls(@Value("${storage.public-asset-base-url:}") String assetBaseUrl,
                           @Value("${storage.public-api-base-url:}") String apiBaseUrl) {
        String chosen = assetBaseUrl != null && !assetBaseUrl.isBlank() ? assetBaseUrl.trim()
                : apiBaseUrl != null && !apiBaseUrl.isBlank() ? apiBaseUrl.trim().replaceAll("/+$", "") + "/public/assets"
                : "/api/v1/public/assets";
        this.base = chosen.replaceAll("/+$", "");
    }

    public String urlFor(String key) {
        return base + "/" + key;
    }
}
