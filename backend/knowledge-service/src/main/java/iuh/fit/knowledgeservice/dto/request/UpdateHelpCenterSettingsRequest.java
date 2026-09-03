package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

// knowledge-helpcenter-admin-plan-v0.1.md §2 D5-D14. Ca 2 field co the null
// (giu nguyen gia tri cu) hoac chuoi rong (tagline rong = xoa gia tri --
// rieng siteName rong la loi 400, khong phai xoa, validate o
// HelpCenterSettingsService).
//
// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D18 -- da bo logoUrl va
// primaryColor: mau dai hero gio la hang so trong code (D20), khong con tuy
// bien theo tenant. Client cu con gui 2 field nay len KHONG gay loi
// (Spring Boot mac dinh tat FAIL_ON_UNKNOWN_PROPERTIES), chi bi bo qua.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateHelpCenterSettingsRequest {
    private String siteName;
    private String tagline;
}
