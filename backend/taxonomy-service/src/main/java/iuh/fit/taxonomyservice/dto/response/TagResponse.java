package iuh.fit.taxonomyservice.dto.response;

import lombok.*;

import java.time.LocalDateTime;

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
    private LocalDateTime createdAt;
}
