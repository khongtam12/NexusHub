package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

import java.time.LocalDateTime;

// Dung cho admin GET/PUT -- co updatedBy. Trang public dung
// PublicHelpCenterSettingsResponse (khong co updatedBy), tach rieng 2 DTO
// theo dung nguyen tac da co o PublicContentResponse (khong lo field noi bo
// ra ngoai qua chung 1 DTO).
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelpCenterSettingsResponse {
    private String siteName;
    private String tagline;
    private LocalDateTime updatedAt;
    private String updatedBy;
}
