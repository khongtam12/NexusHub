package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.UpdateHelpCenterSettingsRequest;
import iuh.fit.knowledgeservice.dto.response.HelpCenterSettingsResponse;
import iuh.fit.knowledgeservice.dto.response.PublicHelpCenterSettingsResponse;
import iuh.fit.knowledgeservice.model.HelpCenterSettings;
import iuh.fit.knowledgeservice.repository.HelpCenterSettingsRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class HelpCenterSettingsService {
    static final String DEFAULT_SITE_NAME = "Help Center";
    static final String DEFAULT_TAGLINE = "Browse articles and guides.";
    static final String DEFAULT_PRIMARY_COLOR = "#0f172a";
    static final int MAX_LOGO_URL_LENGTH = 500;
    private static final Pattern HEX_COLOR = Pattern.compile("#[0-9a-fA-F]{6}");

    private final HelpCenterSettingsRepository settingsRepository;

    public HelpCenterSettingsService(HelpCenterSettingsRepository settingsRepository) {
        this.settingsRepository = settingsRepository;
    }

    @Transactional
    public HelpCenterSettingsResponse getOrCreateForAdmin(String tenantId) {
        HelpCenterSettings settings = settingsRepository.findByTenantId(tenantId)
                .orElseGet(() -> settingsRepository.save(defaultEntity(tenantId)));
        return toResponse(settings);
    }

    @Transactional(readOnly = true)
    public PublicHelpCenterSettingsResponse getForPublic(String tenantId) {
        return settingsRepository.findByTenantId(tenantId)
                .map(s -> PublicHelpCenterSettingsResponse.builder()
                        .siteName(s.getSiteName())
                        .tagline(s.getTagline())
                        .logoUrl(s.getLogoUrl())
                        .primaryColor(s.getPrimaryColor())
                        .build())
                .orElseGet(() -> PublicHelpCenterSettingsResponse.builder()
                        .siteName(DEFAULT_SITE_NAME)
                        .tagline(DEFAULT_TAGLINE)
                        .primaryColor(DEFAULT_PRIMARY_COLOR)
                        .build());
    }

    @Transactional
    public HelpCenterSettingsResponse update(String tenantId, String userId, UpdateHelpCenterSettingsRequest request) {
        HelpCenterSettings settings = settingsRepository.findByTenantId(tenantId)
                .orElseGet(() -> defaultEntity(tenantId));

        if (request.getSiteName() != null) {
            String siteName = request.getSiteName().trim();
            if (siteName.isEmpty() || siteName.length() > 80) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "siteName must be 1-80 characters");
            }
            settings.setSiteName(siteName);
        }

        if (request.getTagline() != null) {
            String tagline = request.getTagline();
            if (tagline.length() > 160) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "tagline must be at most 160 characters");
            }
            settings.setTagline(tagline.isEmpty() ? null : tagline);
        }

        if (request.getLogoUrl() != null) {
            settings.setLogoUrl(normalizeLogoUrl(request.getLogoUrl()));
        }

        if (request.getPrimaryColor() != null) {
            String color = request.getPrimaryColor().trim();
            if (!HEX_COLOR.matcher(color).matches()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "primaryColor must look like #1a2b3c");
            }
            settings.setPrimaryColor(color.toLowerCase(Locale.ROOT));
        }

        settings.setUpdatedBy(userId);
        return toResponse(settingsRepository.save(settings));
    }

    /** The logo is shown on a public page, so only absolute http(s) links are kept. */
    static String normalizeLogoUrl(String logoUrl) {
        String trimmed = logoUrl.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_LOGO_URL_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "logoUrl must be at most " + MAX_LOGO_URL_LENGTH + " characters");
        }
        try {
            URI uri = new URI(trimmed);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!(scheme.equals("https") || scheme.equals("http")) || uri.getHost() == null) {
                throw new URISyntaxException(trimmed, "not an absolute http(s) URL");
            }
        } catch (URISyntaxException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "logoUrl must be an http(s) URL");
        }
        return trimmed;
    }

    private HelpCenterSettings defaultEntity(String tenantId) {
        return HelpCenterSettings.builder()
                .tenantId(tenantId)
                .siteName(DEFAULT_SITE_NAME)
                .tagline(DEFAULT_TAGLINE)
                .primaryColor(DEFAULT_PRIMARY_COLOR)
                .build();
    }

    private HelpCenterSettingsResponse toResponse(HelpCenterSettings settings) {
        return HelpCenterSettingsResponse.builder()
                .siteName(settings.getSiteName())
                .tagline(settings.getTagline())
                .logoUrl(settings.getLogoUrl())
                .primaryColor(settings.getPrimaryColor())
                .updatedAt(settings.getUpdatedAt())
                .updatedBy(settings.getUpdatedBy())
                .build();
    }
}
