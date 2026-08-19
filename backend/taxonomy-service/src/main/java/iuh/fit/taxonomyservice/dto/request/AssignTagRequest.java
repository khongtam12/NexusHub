package iuh.fit.taxonomyservice.dto.request;

import iuh.fit.taxonomyservice.model.EntityType;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssignTagRequest {
    private EntityType entityType;
    private String entityId;
    private String createdBy;
}
