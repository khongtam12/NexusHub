package iuh.fit.taxonomyservice.dto.request;

import iuh.fit.taxonomyservice.model.AttributeDataType;
import iuh.fit.taxonomyservice.model.EntityType;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateAttributeDefinitionRequest {
    private EntityType entityType;
    private String key;
    private String label;
    private AttributeDataType dataType;
}
