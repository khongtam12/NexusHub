package iuh.fit.conversationservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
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

    @JsonProperty("isDefault")
    private boolean isDefault;

    @JsonProperty("isArchived")
    private boolean isArchived;

    private boolean officeHoursEnabled;
    private String workingDays;
    private String startTime;
    private String endTime;
    private String timezone;
    private boolean awayMessageEnabled;
    private String outOfOfficeMessage;
    private List<TeamInboxMemberResponse> members;
}
