package iuh.fit.contactservice.dto.request;

import iuh.fit.contactservice.model.ChannelType;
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
    private ChannelType channelType;
}