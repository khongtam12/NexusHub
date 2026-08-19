package iuh.fit.contactservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateCompanyRequest {
    private String name;
    private String website;
    private String industry;
    private Integer size;
}
