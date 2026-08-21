package iuh.fit.conversationservice.dto.response;


import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TeammateInboxLimit {
    private String id;
    private String name;
    private boolean isPrimary;
    private int maxAssignmentLimit;
}
