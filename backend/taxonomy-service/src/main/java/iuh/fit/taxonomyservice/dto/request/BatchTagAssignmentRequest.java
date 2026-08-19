package iuh.fit.taxonomyservice.dto.request;

import iuh.fit.taxonomyservice.model.EntityType;
import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BatchTagAssignmentRequest {
    private String tenantId;
    private EntityType entityType;
    private List<String> entityIds;
}
