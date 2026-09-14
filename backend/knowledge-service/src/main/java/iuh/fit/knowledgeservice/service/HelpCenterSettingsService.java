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

@Service
public class HelpCenterSettingsService {
    static final String DEFAULT_SITE_NAME = "Help Center";
    static final String DEFAULT_TAGLINE = "Browse articles and guides.";
    static final String DEFAULT_PRIMARY_COLOR = "#0f172a";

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
                        .build())
                .orElseGet(() -> PublicHelpCenterSettingsResponse.builder()
                        .siteName(DEFAULT_SITE_NAME)
                        .tagline(DEFAULT_TAGLINE)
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

        settings.setUpdatedBy(userId);
        return toResponse(settingsRepository.save(settings));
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
                .updatedAt(settings.getUpdatedAt())
                .updatedBy(settings.getUpdatedBy())
                .build();
    }
}
