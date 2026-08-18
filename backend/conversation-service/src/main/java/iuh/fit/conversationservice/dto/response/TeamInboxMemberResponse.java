package iuh.fit.conversationservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TeamInboxMemberResponse {
    private String memberId;
    private String roleInInbox;
    private boolean isPrimary;
    private String name;
    private String email;
    private String avatarUrl;
}
