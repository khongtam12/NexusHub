package iuh.fit.notificationservice.listener;

import iuh.fit.notificationservice.dto.event.WorkspaceOwnerChangedEvent;
import iuh.fit.notificationservice.service.EmailService;
import iuh.fit.notificationservice.service.EmailTemplateType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class WorkspaceOwnerEventListener {

    private static final Map<String, String> ACTION_DESCRIPTIONS = Map.of(
            "PROMOTED", "đã thêm %s làm owner",
            "REMOVED", "đã gỡ quyền owner của %s",
            "TRANSFERRED", "đã chuyển quyền owner cho %s");

    private final EmailService emailService;

    @RabbitListener(queues = "workspace.owner.changed")
    public void handleOwnerChanged(WorkspaceOwnerChangedEvent event) {
        String template = ACTION_DESCRIPTIONS.getOrDefault(event.getAction(), "đã thay đổi owner liên quan tới %s");
        Map<String, Object> variables = Map.of(
                "name", event.getRecipientName(),
                "workspaceName", event.getWorkspaceName(),
                "actorName", event.getActorName(),
                "change", template.formatted(event.getTargetName()));
        try {
            emailService.sendTemplatedEmail(
                    event.getEmail(),
                    "Thay đổi owner của workspace " + event.getWorkspaceName(),
                    EmailTemplateType.OWNER_CHANGED,
                    variables);
        } catch (Exception e) {
            log.error("Failed to send owner change email for tenant {}: {}", event.getTenantId(), e.getMessage());
        }
    }
}
