package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicHelpCenterSettingsResponse {
    private String siteName;
    private String tagline;
    private String logoUrl;
    private String primaryColor;
}
