package iuh.fit.contactservice.model;

import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class SegmentRule {
    // Node nhom (khi operator + conditions co gia tri)
    private String operator;
    private List<SegmentRule> conditions;

    // Node la (khi type co gia tri)
    private String type;
    private String field;
    private String key;
    private String tagId;
    private String comparator;
    private Object value;
}
