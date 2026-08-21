package iuh.fit.contactservice.dto.request;

import iuh.fit.contactservice.model.SegmentEntityType;
import iuh.fit.contactservice.model.SegmentRule;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateSegmentRequest {
    private String name;
    private SegmentEntityType entityType;
    private SegmentRule rule;
}
