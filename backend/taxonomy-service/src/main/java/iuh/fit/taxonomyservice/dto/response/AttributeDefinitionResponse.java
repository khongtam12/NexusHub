package iuh.fit.taxonomyservice.dto.response;

import lombok.*;

import java.time.LocalDateTime;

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
    private String optionsJson;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime archivedAt;
}
