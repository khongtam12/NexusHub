package iuh.fit.contactservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IdentifyContactRequest {
    private String name;
    private String email;
    private String phone;
}
