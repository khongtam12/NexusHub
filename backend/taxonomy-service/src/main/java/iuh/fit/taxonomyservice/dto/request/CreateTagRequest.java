package iuh.fit.taxonomyservice.dto.request;

import iuh.fit.taxonomyservice.model.EntityType;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateTagRequest {
    private EntityType entityType;
    private String name;
    private String color;
}
