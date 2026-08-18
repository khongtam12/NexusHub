package iuh.fit.identityservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkspaceConfigDto {
    private String id;
    private String name;
    private String customerFacingName;
    private String appId;
    private String timezone;
    private boolean enableCompanies;
    private boolean preventCompanyUpdates;
    private boolean enableTestWorkspace;
    private boolean showAttribution;
    private boolean disableTeamMentions;
    private boolean hideCsatScores;
}
