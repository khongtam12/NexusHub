package iuh.fit.notificationservice.dto.response;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class StartMailboxConnectResponse {
    private String authUrl;
    private String state;
    private String provider;
}
