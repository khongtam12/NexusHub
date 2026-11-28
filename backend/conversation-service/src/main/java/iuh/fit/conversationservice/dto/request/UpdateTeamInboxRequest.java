package iuh.fit.conversationservice.dto.request;

import iuh.fit.conversationservice.model.AssignmentMethod;
import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateTeamInboxRequest {
    private AssignmentMethod assignmentMethod;
    private Boolean selfAssignOnReply;
    private Boolean presenceEnabled;
    private Boolean ignoreAwayStatus;
    private Integer maxAssignmentLimit;
    private Boolean isDefault;
    private String name;
    private String description;
    private Boolean officeHoursEnabled;
    private String workingDays;
    private String startTime;
    private String endTime;
    private String timezone;
    private Boolean awayMessageEnabled;
    private String outOfOfficeMessage;

    private List<String> memberIds;
    private List<String> secondaryMemberIds;
    private String managerId;
}
