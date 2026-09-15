package iuh.fit.conversationservice.dto.response;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class EmailTemplatePreviewResponse {
    private String subject;
    private String bodyHtml;
    private String bodyText;
}
