package iuh.fit.contactservice.dto.request;

import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BatchTagAssignmentRequest {
    private String tenantId;
    private String entityType;
    private List<String> entityIds;
}
