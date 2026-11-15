package iuh.fit.workspaceservice.dto.request;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TenantDTO {
    private String name;
    /** @deprecated Onboarding input only. It no longer grants a workspace quota. */
    @Deprecated
    private Integer maxAgents;
    private String companySizeBand;
    @JsonAlias("expectedFullMembers")
    private Integer expectedAgents;
    private String creatorUserId;
}
