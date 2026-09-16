package iuh.fit.conversationservice.dto.request;

import lombok.Data;

import java.util.Map;

@Data
public class EmailTemplatePreviewRequest {
    private String subject;
    private String bodyHtml;
    private String bodyText;
    private Map<String, String> variables;
}
