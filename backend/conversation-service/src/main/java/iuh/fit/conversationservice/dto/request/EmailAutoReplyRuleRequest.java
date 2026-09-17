package iuh.fit.conversationservice.dto.request;

import iuh.fit.conversationservice.model.AutoReplyScopeType;
import iuh.fit.conversationservice.model.AutoReplySendPolicy;
import iuh.fit.conversationservice.model.AutoReplyTriggerType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.Map;

@Data
public class EmailAutoReplyRuleRequest {

    @NotBlank
    private String tenantId;

    @NotBlank
    private String name;

    private Boolean enabled;

    private Integer priority;

    @NotNull
    private AutoReplyScopeType scopeType;

    private String inboxId;

    private String channelId;

    @NotNull
    private AutoReplyTriggerType triggerType;

    @NotBlank
    private String templateId;

    @NotNull
    private AutoReplySendPolicy sendPolicy;

    private Integer cooldownMinutes;

    private Map<String, Object> conditions;
}
