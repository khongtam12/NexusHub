package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelpCenterSettingsResponse {
    private String siteName;
    private String tagline;
    private String logoUrl;
    private String primaryColor;
    private LocalDateTime updatedAt;
    private String updatedBy;
}
