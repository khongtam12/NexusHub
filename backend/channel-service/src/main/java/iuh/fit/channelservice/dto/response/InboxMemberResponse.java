package iuh.fit.channelservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InboxMemberResponse {
    private String id;
    private String tenantId;
    private String inboxId;
    private String memberId;
    private String roleInInbox;
    private boolean isPrimary;
    private LocalDateTime createdAt;
}
