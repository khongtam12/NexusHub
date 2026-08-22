package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SavedViewResponse {
    private String id;
    private String tenantId;
    private String ownerId;
    private String name;
    private String filterJson;
    private boolean shared;
    private LocalDateTime createdAt;
}
