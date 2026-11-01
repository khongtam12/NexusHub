package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.client.IdentityClient;
import iuh.fit.membershipservice.client.WorkspaceClient;
import iuh.fit.membershipservice.config.RabbitMQConfig;
import iuh.fit.membershipservice.dto.event.WorkspaceOwnerChangedEvent;
import iuh.fit.membershipservice.dto.response.UserResponse;
import iuh.fit.membershipservice.dto.response.WorkspaceNameResponse;
import iuh.fit.membershipservice.model.OwnerEventAction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class WorkspaceOwnerNotifier {

    private static final String DEFAULT_WORKSPACE_NAME = "your workspace";

    private final IdentityClient identityClient;
    private final WorkspaceClient workspaceClient;
    private final RabbitTemplate rabbitTemplate;

    public void notifyAfterCommit(String tenantId, String actorUserId, String targetUserId,
            OwnerEventAction action, Collection<String> ownerUserIds) {
        Set<String> recipients = new LinkedHashSet<>(ownerUserIds);
        recipients.add(targetUserId);
        Runnable notification = () -> send(tenantId, actorUserId, targetUserId, action, recipients);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            notification.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                notification.run();
            }
        });
    }

    private void send(String tenantId, String actorUserId, String targetUserId, OwnerEventAction action,
            Set<String> recipients) {
        try {
            String workspaceName = workspaceName(tenantId);
            String actorName = displayName(findUser(actorUserId));
            String targetName = displayName(findUser(targetUserId));
            for (String recipientId : recipients) {
                UserResponse recipient = findUser(recipientId);
                if (recipient == null || recipient.getEmail() == null || recipient.getEmail().isBlank()) {
                    continue;
                }
                rabbitTemplate.convertAndSend(RabbitMQConfig.OWNER_CHANGED_QUEUE, WorkspaceOwnerChangedEvent.builder()
                        .tenantId(tenantId)
                        .workspaceName(workspaceName)
                        .email(recipient.getEmail())
                        .recipientName(displayName(recipient))
                        .actorName(actorName)
                        .targetName(targetName)
                        .action(action.name())
                        .build());
            }
        } catch (RuntimeException e) {
            log.warn("Could not send owner change notification for tenant {}: {}", tenantId, e.getMessage());
        }
    }

    private String workspaceName(String tenantId) {
        try {
            WorkspaceNameResponse workspace = workspaceClient.getWorkspace(tenantId);
            return workspace != null && workspace.name() != null ? workspace.name() : DEFAULT_WORKSPACE_NAME;
        } catch (RuntimeException e) {
            log.warn("Could not read workspace name of tenant {}: {}", tenantId, e.getMessage());
            return DEFAULT_WORKSPACE_NAME;
        }
    }

    private UserResponse findUser(String userId) {
        try {
            return identityClient.findUserById(userId);
        } catch (RuntimeException e) {
            log.warn("Could not read user {}: {}", userId, e.getMessage());
            return null;
        }
    }

    private String displayName(UserResponse user) {
        return WorkspaceOwnerNames.of(user);
    }
}
