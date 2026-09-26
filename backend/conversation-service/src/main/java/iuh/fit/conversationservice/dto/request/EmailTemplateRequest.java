package iuh.fit.conversationservice.dto.request;

import iuh.fit.conversationservice.dto.common.EmailTemplateAttachmentDto;
import iuh.fit.conversationservice.model.AutoReplyTriggerType;
import iuh.fit.conversationservice.model.EmailTemplateType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Data
public class EmailTemplateRequest {

    @NotBlank
    private String tenantId;

    @NotBlank
    private String name;

    private String description;

    @NotNull
    private EmailTemplateType templateType;

    private AutoReplyTriggerType triggerContext;

    private String language;

    @NotBlank
    private String subject;

    private String bodyHtml;

    private String bodyText;

    private Map<String, Object> variablesSchema;

    private Boolean active;

    private String actorId;

    private List<EmailTemplateAttachmentDto> attachments = new ArrayList<>();
}
