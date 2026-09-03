package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

// Epic Help Center admin (rut gon) -- knowledge-helpcenter-admin-plan-v0.1.md
// §2 D6/D11. Rieng cho trang public: KHONG co updatedBy (id nguoi dung noi
// bo), KHONG duoc tao row moi trong DB khi goi (D6) -- xem
// KnowledgePublicContentService.getPublicSettings().
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicHelpCenterSettingsResponse {
    private String siteName;
    private String tagline;
}
