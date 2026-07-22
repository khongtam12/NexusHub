package iuh.fit.channelservice.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssignMemberRequest {
    private String memberId;
    private String roleInInbox;
    private boolean isPrimary;
}
