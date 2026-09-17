package iuh.fit.conversationservice.dto.response;

import iuh.fit.conversationservice.model.AutoReplyScopeType;
import iuh.fit.conversationservice.model.AutoReplySendPolicy;
import iuh.fit.conversationservice.model.AutoReplyTriggerType;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

@Data
@Builder
public class EmailAutoReplyRuleResponse {
    private String id;
    private String tenantId;
    private String name;
    private Boolean enabled;
    private Integer priority;
    private AutoReplyScopeType scopeType;
    private String inboxId;
    private String inboxName;
    private String channelId;
    private AutoReplyTriggerType triggerType;
    private String templateId;
    private String templateName;
    private AutoReplySendPolicy sendPolicy;
    private Integer cooldownMinutes;
    private Map<String, Object> conditions;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
