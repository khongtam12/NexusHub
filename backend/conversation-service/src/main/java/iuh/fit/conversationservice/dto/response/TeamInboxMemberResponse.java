package iuh.fit.conversationservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class TeamInboxMemberResponse {
    private String memberId;
    private String roleInInbox;
    private Integer roundRobinPosition;
    @JsonProperty("isPrimary")
    private boolean isPrimary;
    private String name;
    private String email;
    private String avatarUrl;
}
