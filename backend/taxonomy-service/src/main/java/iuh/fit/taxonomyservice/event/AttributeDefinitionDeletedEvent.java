package iuh.fit.taxonomyservice.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttributeDefinitionDeletedEvent {
    private String tenantId;
    private String entityType;
    private String attributeId;
    private String attributeKey;
}
