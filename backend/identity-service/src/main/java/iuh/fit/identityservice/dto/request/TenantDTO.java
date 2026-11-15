package iuh.fit.identityservice.dto.request;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TenantDTO {
    private String name;
    private Integer maxAgents;
    private String companySizeBand;
    @JsonAlias("expectedFullMembers")
    private Integer expectedAgents;
    private String creatorUserId;
}
