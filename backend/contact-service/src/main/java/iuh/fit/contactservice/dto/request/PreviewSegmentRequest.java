package iuh.fit.contactservice.dto.request;

import iuh.fit.contactservice.model.SegmentEntityType;
import iuh.fit.contactservice.model.SegmentRule;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PreviewSegmentRequest {
    private SegmentEntityType entityType;
    private SegmentRule rule;
}
