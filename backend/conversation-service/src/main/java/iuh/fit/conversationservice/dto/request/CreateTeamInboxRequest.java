package iuh.fit.conversationservice.dto.request;

import iuh.fit.conversationservice.model.AssignmentMethod;
import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateTeamInboxRequest {
    private String userId;
    private String tenantId;
    private String name;
    private String description;
    private AssignmentMethod assignmentMethod;
    private boolean ignoreAwayStatus;
    private Integer maxAssignmentLimit;
    private boolean isDefault;
    private List<String> memberIds;
    private List<String> secondaryMemberIds;
    private List<String> channelIds;

    // Office Hours Configuration
    private boolean officeHoursEnabled;
    private String workingDays;
    private String startTime;
    private String endTime;
    private String timezone;
    private String outOfOfficeMessage;

    // Reply Time Configuration
    private boolean replyTimeEnabled;
    private String expectedReplyTime;
}
