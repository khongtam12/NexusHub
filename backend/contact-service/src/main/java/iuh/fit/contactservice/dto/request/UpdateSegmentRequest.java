package iuh.fit.contactservice.dto.request;

import iuh.fit.contactservice.model.SegmentRule;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateSegmentRequest {
    private String name;
    private SegmentRule rule;
}
