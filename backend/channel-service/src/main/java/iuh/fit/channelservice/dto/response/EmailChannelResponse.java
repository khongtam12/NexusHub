package iuh.fit.channelservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailChannelResponse {
    private String id;
    private String displayName;
    private String mailboxEmail;
    private String mailProvider;
    private String targetInboxId;
    private String targetInboxName;
    private Boolean isActive;
}
