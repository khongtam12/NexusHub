package iuh.fit.conversationservice.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ReportQueryParams {
    private String from;
    private String to;
    private String tz;
    private String inboxId;
    private String channelType;
    private String agentId;
}
