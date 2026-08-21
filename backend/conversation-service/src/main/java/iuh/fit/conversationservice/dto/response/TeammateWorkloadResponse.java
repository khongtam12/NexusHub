package iuh.fit.conversationservice.dto.response;

import lombok.*;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TeammateWorkloadResponse {
    private String teammateId;
    private String name;
    private String email;
    private String avatarUrl;
    private List<TeammateInboxLimit> inboxes;
}
