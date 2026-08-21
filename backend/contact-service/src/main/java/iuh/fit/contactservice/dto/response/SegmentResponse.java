package iuh.fit.contactservice.dto.response;

import iuh.fit.contactservice.model.SegmentRule;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SegmentResponse {
    private String id;
    private String tenantId;
    private String name;
    private String entityType;
    private SegmentRule rule;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
