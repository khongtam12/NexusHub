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
}
