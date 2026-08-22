package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

// Mirror của taxonomy-service.dto.response.TagResponse.
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TagResponse {
    private String id;
    private String tenantId;
    private String entityType;
    private String name;
    private String color;
}
