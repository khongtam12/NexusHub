package iuh.fit.contactservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttributeDefinitionResponse {
    private String id;
    private String tenantId;
    private String entityType;
    private String key;
    private String label;
    private String dataType;
}
