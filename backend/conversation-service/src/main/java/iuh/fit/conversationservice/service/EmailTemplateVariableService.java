package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.response.EmailTemplateVariableResponse;
import iuh.fit.conversationservice.model.AutoReplyScopeType;
import iuh.fit.conversationservice.model.AutoReplyTriggerType;
import iuh.fit.conversationservice.model.EmailTemplateType;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

@Service
public class EmailTemplateVariableService {

    private static final List<EmailTemplateType> ALL_TEMPLATE_TYPES = Arrays.asList(EmailTemplateType.values());
    private static final List<AutoReplyScopeType> ALL_SCOPE_TYPES = Arrays.asList(AutoReplyScopeType.values());

    private final List<EmailTemplateVariableResponse> variables = List.of(
            variable(
                    "customer_name",
                    "Customer name",
                    "Customer",
                    "Display name of the customer who sent the email.",
                    "John Doe",
                    true,
                    ALL_TEMPLATE_TYPES,
                    List.of(),
                    ALL_SCOPE_TYPES
            ),
            variable(
                    "customer_email",
                    "Customer email",
                    "Customer",
                    "Email address of the customer who sent the email.",
                    "john@example.com",
                    true,
                    ALL_TEMPLATE_TYPES,
                    List.of(),
                    ALL_SCOPE_TYPES
            ),
            variable(
                    "inbox_name",
                    "Inbox name",
                    "Inbox",
                    "Name of the team inbox receiving the conversation.",
                    "Support",
                    false,
                    ALL_TEMPLATE_TYPES,
                    List.of(),
                    List.of(AutoReplyScopeType.INBOX, AutoReplyScopeType.CHANNEL)
            ),
            variable(
                    "workspace_name",
                    "Workspace name",
                    "Workspace",
                    "Workspace name shown to customers.",
                    "NexusHub",
                    false,
                    ALL_TEMPLATE_TYPES,
                    List.of(),
                    ALL_SCOPE_TYPES
            ),
            variable(
                    "mailbox_email",
                    "Mailbox email",
                    "Mailbox",
                    "Email mailbox used to receive and send replies.",
                    "support@nexushub.io",
                    false,
                    ALL_TEMPLATE_TYPES,
                    List.of(),
                    List.of(AutoReplyScopeType.INBOX, AutoReplyScopeType.CHANNEL)
            ),
            variable(
                    "subject",
                    "Original subject",
                    "Email",
                    "Subject of the inbound email.",
                    "Need help with my order",
                    false,
                    ALL_TEMPLATE_TYPES,
                    List.of(),
                    ALL_SCOPE_TYPES
            ),
            variable(
                    "response_time",
                    "Response time",
                    "Rule",
                    "Expected response time configured for the reply.",
                    "24 hours",
                    false,
                    List.of(EmailTemplateType.AUTO_REPLY),
                    List.of(
                            AutoReplyTriggerType.ALWAYS,
                            AutoReplyTriggerType.FIRST_MESSAGE_ONLY,
                            AutoReplyTriggerType.OUTSIDE_OFFICE_HOURS,
                            AutoReplyTriggerType.HOLIDAY,
                            AutoReplyTriggerType.CUSTOM_RULE
                    ),
                    ALL_SCOPE_TYPES
            ),
            variable(
                    "office_hours",
                    "Office hours",
                    "Rule",
                    "Configured working hours for outside-office-hours replies.",
                    "Mon-Fri, 08:00-17:00",
                    false,
                    List.of(EmailTemplateType.AUTO_REPLY),
                    List.of(AutoReplyTriggerType.OUTSIDE_OFFICE_HOURS),
                    ALL_SCOPE_TYPES
            ),
            variable(
                    "holiday_name",
                    "Holiday name",
                    "Rule",
                    "Matched holiday name when the holiday trigger is used.",
                    "New Year Holiday",
                    false,
                    List.of(EmailTemplateType.AUTO_REPLY),
                    List.of(AutoReplyTriggerType.HOLIDAY),
                    ALL_SCOPE_TYPES
            ),
            variable(
                    "conversation_id",
                    "Conversation ID",
                    "Conversation",
                    "Internal conversation identifier for support references.",
                    "03e2c0eb-5501-4d64-b60e-992e87b29618",
                    false,
                    ALL_TEMPLATE_TYPES,
                    List.of(),
                    ALL_SCOPE_TYPES
            )
    );

    public List<EmailTemplateVariableResponse> list(
            EmailTemplateType templateType,
            AutoReplyTriggerType triggerType,
            AutoReplyScopeType scopeType
    ) {
        return variables.stream()
                .filter(variable -> supportsTemplateType(variable, templateType))
                .filter(variable -> supportsTriggerType(variable, triggerType))
                .filter(variable -> supportsScopeType(variable, scopeType))
                .sorted(Comparator
                        .comparing(EmailTemplateVariableResponse::getCategory)
                        .thenComparing(EmailTemplateVariableResponse::getKey))
                .toList();
    }

    private boolean supportsTemplateType(EmailTemplateVariableResponse variable, EmailTemplateType templateType) {
        return templateType == null
                || variable.getTemplateTypes() == null
                || variable.getTemplateTypes().isEmpty()
                || variable.getTemplateTypes().contains(templateType);
    }

    private boolean supportsTriggerType(EmailTemplateVariableResponse variable, AutoReplyTriggerType triggerType) {
        return triggerType == null
                || variable.getTriggerTypes() == null
                || variable.getTriggerTypes().isEmpty()
                || variable.getTriggerTypes().contains(triggerType);
    }

    private boolean supportsScopeType(EmailTemplateVariableResponse variable, AutoReplyScopeType scopeType) {
        return scopeType == null
                || variable.getScopeTypes() == null
                || variable.getScopeTypes().isEmpty()
                || variable.getScopeTypes().contains(scopeType);
    }

    private EmailTemplateVariableResponse variable(
            String key,
            String label,
            String category,
            String description,
            String example,
            boolean required,
            List<EmailTemplateType> templateTypes,
            List<AutoReplyTriggerType> triggerTypes,
            List<AutoReplyScopeType> scopeTypes
    ) {
        return EmailTemplateVariableResponse.builder()
                .key(key)
                .token("{{" + key + "}}")
                .label(label)
                .category(category)
                .description(description)
                .example(example)
                .required(required)
                .templateTypes(templateTypes)
                .triggerTypes(triggerTypes)
                .scopeTypes(scopeTypes)
                .build();
    }
}
