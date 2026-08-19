package iuh.fit.taxonomyservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateAttributeDefinitionRequest {
    private String label;
}
