package iuh.fit.notificationservice.dto.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailChannelLifecycleEvent {
    private String eventType;
    private String tenantId;
    private String channelId;
    private String provider;
    private String mailboxEmail;
    private Boolean active;
}
