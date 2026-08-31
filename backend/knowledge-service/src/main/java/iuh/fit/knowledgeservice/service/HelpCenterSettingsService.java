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

// Help Center admin (rut gon) -- knowledge-helpcenter-admin-plan-v0.1.md §2
// D5/D6/D13/D14, §3.2. Ba hanh vi CO Y tach ten ro rang, khong gop chung:
// - getOrCreateForAdmin(): admin GET, TAO row mac dinh neu tenant chua co.
// - getForPublic(): public GET, KHONG BAO GIO tao row -- goi voi tenantId
//   tuy y tu URL (khong xac thuc), tao row o day se cho phep bat ky ai bom
//   rac vao DB bang UUID ngau nhien (D6).
// - update(): partial update, validate truoc khi luu -- validate o day
//   (khong chi o DTO) vi getForPublic() khong di qua DTO request, du lieu
//   ban lot vao DB bang duong khac se tran thang ra public.
//
// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D18/D19 -- logoUrl va
// primaryColor da bi cat khoi MOI DTO (request lan response). Cot DB va 2
// truong entity tuong ung VAN GIU: primary_color dang NOT NULL, bo truong
// khoi entity se lam ban ghi moi vi pham rang buoc, ma ddl-auto=update thi
// khong bao gio tu xoa cot. Xoa cot (neu muon) la migration SQL tay rieng.
@Service
public class HelpCenterSettingsService {
    static final String DEFAULT_SITE_NAME = "Help Center";
    static final String DEFAULT_TAGLINE = "Browse articles and guides.";
    // Chi con dung lam gia tri mac dinh cho cot NOT NULL con lai trong DB
    // (D19) -- KHONG con di ra API, mau hero nam trong help-center-shell.tsx.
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
