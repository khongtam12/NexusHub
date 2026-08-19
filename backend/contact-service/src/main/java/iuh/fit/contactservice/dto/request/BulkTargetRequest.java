package iuh.fit.contactservice.dto.request;

import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BulkTargetRequest {
    private List<String> contactIds;
    private String segmentId;
}
