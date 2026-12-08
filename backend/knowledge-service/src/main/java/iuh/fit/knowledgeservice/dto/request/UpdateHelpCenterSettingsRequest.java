package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateHelpCenterSettingsRequest {
    private String siteName;
    private String tagline;
    /** Empty string removes the logo. */
    private String logoUrl;
    /** {@code #rrggbb}. */
    private String primaryColor;
}
