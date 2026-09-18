package iuh.fit.conversationservice.dto.response;

import iuh.fit.conversationservice.model.AutoReplyScopeType;
import iuh.fit.conversationservice.model.AutoReplyTriggerType;
import iuh.fit.conversationservice.model.EmailTemplateType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailTemplateVariableResponse {
    private String key;
    private String token;
    private String label;
    private String category;
    private String description;
    private String example;
    private Boolean required;
    private List<EmailTemplateType> templateTypes;
    private List<AutoReplyTriggerType> triggerTypes;
    private List<AutoReplyScopeType> scopeTypes;
}
