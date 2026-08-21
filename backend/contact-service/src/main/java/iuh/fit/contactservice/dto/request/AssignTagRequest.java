package iuh.fit.contactservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssignTagRequest {
    private String entityType;
    private String entityId;
    private String createdBy;
}
