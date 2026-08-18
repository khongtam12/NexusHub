package iuh.fit.workspaceservice.dto.request;


import lombok.Data;

@Data
public class UpdateWorkspaceSettingsRequest {
    private String name;
    private String customerFacingName;
    private String timezone;
    private Boolean enableCompanies;
    private Boolean preventCompanyUpdates;
    private Boolean enableTestWorkspace;
    private Boolean showAttribution;
    private Boolean disableTeamMentions;
    private Boolean hideCsatScores;
}
