package iuh.fit.channelservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateGuestContactRequest {
    private String tenantId;
    private String guestId;
    private String name;
    private String channelType;
    private String avatarUrl;
    private String email;
    private String phone;
    private java.util.Map<String, Object> customAttributes;
}
