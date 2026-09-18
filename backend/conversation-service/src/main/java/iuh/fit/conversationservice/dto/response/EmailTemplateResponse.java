package iuh.fit.conversationservice.dto.response;

import iuh.fit.conversationservice.dto.common.EmailTemplateAttachmentDto;
import iuh.fit.conversationservice.model.AutoReplyTriggerType;
import iuh.fit.conversationservice.model.EmailTemplateType;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Data
@Builder
public class EmailTemplateResponse {
    private String id;
    private String tenantId;
    private String name;
    private String description;
    private EmailTemplateType templateType;
    private AutoReplyTriggerType triggerContext;
    private String language;
    private String subject;
    private String bodyHtml;
    private String bodyText;
    private Map<String, Object> variablesSchema;
    private Boolean active;
    private String createdBy;
    private String updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private List<EmailTemplateAttachmentDto> attachments;
}
