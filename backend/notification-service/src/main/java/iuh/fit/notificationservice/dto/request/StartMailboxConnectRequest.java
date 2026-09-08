package iuh.fit.notificationservice.dto.request;

import lombok.Data;

@Data
public class StartMailboxConnectRequest {
    private String tenantId;
    private String displayName;
    private String redirectUri;
}
