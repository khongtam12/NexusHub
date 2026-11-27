package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelpCenterFeedbackRequest {
    private String visitorId;
    private Boolean helpful;
    private String reason;
    private String comment;
}
