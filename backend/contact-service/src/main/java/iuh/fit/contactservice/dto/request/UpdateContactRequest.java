package iuh.fit.contactservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateContactRequest {
    private String name;
    private String email;
    private String phone;
    private String avatarUrl;
    private Boolean emailSubscribed;
}
