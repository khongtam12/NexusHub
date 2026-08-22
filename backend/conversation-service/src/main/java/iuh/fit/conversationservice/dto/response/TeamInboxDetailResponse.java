package iuh.fit.conversationservice.dto.response;

import lombok.*;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TeamInboxDetailResponse {
    private String id;
    private String name;
    private String description;
    private String assignmentMethod;
    private Boolean selfAssignOnReply;
    private Boolean presenceEnabled;
    private Boolean ignoreAwayStatus;
    private Integer maxAssignmentLimit;
    private boolean isDefault;
    private boolean officeHoursEnabled;
    private String workingDays;
    private String startTime;
    private String endTime;
    private String timezone;
    private List<TeamInboxMemberResponse> members;
}
