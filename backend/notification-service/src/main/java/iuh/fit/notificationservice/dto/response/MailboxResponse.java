package iuh.fit.notificationservice.dto.response;

import lombok.Builder;
import lombok.Data;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MailboxResponse {

    private String id;

    private String tenantId;

    private String provider;

    private String mailboxEmail;

    private String displayName;

    private String status;

    private String channelId;

    private Boolean channelActive;
}
