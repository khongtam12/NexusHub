package iuh.fit.notificationservice.listener;

import iuh.fit.notificationservice.config.EmailChannelLifecycleRabbitConfig;
import iuh.fit.notificationservice.dto.event.EmailChannelLifecycleEvent;
import iuh.fit.notificationservice.exception.MailboxOwnershipConflictException;
import iuh.fit.notificationservice.model.MailboxConnection;
import iuh.fit.notificationservice.repository.MailboxConnectionRepository;
import iuh.fit.notificationservice.service.MailboxOwnershipGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class EmailChannelLifecycleListener {
    private final MailboxOwnershipGuard mailboxOwnershipGuard;
    private final MailboxConnectionRepository mailboxConnectionRepository;

    @RabbitListener(queues = EmailChannelLifecycleRabbitConfig.QUEUE)
    public void handle(EmailChannelLifecycleEvent event) {
     try{

        if (event == null || event.getChannelId() == null || event.getChannelId().isBlank()) {
            log.warn("[EMAIL_CHANNEL] Invalid lifecycle event: {}", event);
            return;
        }

        if ("EMAIL_CHANNEL_CREATED".equalsIgnoreCase(event.getEventType())) {
            handleCreated(event);
            return;
        }

        if ("EMAIL_CHANNEL_STATUS_CHANGED".equalsIgnoreCase(event.getEventType())) {
            handleStatusChanged(event);
            return;
        }

        log.warn("[EMAIL_CHANNEL] Unsupported eventType={}", event.getEventType());

    } catch (MailboxOwnershipConflictException ex) {
        log.warn("[EMAIL_CHANNEL] Ownership conflict event={} reason={}",
                event,
                ex.getMessage());
    } catch (Exception ex) {
        log.error("[EMAIL_CHANNEL] Failed to handle lifecycle event={}: {}",
                event,
                ex.getMessage(),
                ex);
        throw ex;
    }
}

    private void handleCreated(EmailChannelLifecycleEvent event) {
        Optional<MailboxConnection> optional = mailboxConnectionRepository
                .findByTenantIdAndProviderAndMailboxEmail(
                        event.getTenantId(),
                        event.getProvider(),
                        event.getMailboxEmail()
                );

        if (optional.isEmpty()) {
            log.warn("[EMAIL_CHANNEL] No mailbox connection found for tenantId={} provider={} mailboxEmail={} channelId={}",
                    event.getTenantId(),
                    event.getProvider(),
                    event.getMailboxEmail(),
                    event.getChannelId());
            return;
        }

        MailboxConnection connection = optional.get();

        boolean nextActive = Boolean.TRUE.equals(event.getActive());

        if (nextActive) {
            mailboxOwnershipGuard.assertCanActivate(
                    event.getTenantId(),
                    event.getChannelId(),
                    event.getProvider(),
                    event.getMailboxEmail()
            );
        }
        connection.setChannelId(event.getChannelId());
        connection.setChannelActive(Boolean.TRUE.equals(event.getActive()));
        connection.setUpdatedAt(LocalDateTime.now());

        mailboxConnectionRepository.save(connection);

        log.info("[EMAIL_CHANNEL] Linked mailbox={} provider={} to channelId={} active={}",
                connection.getMailboxEmail(),
                connection.getProvider(),
                connection.getChannelId(),
                connection.getChannelActive());
    }

    private void handleStatusChanged(EmailChannelLifecycleEvent event) {
        Optional<MailboxConnection> optional = mailboxConnectionRepository.findByChannelId(event.getChannelId());

        if (optional.isEmpty()
                && event.getTenantId() != null && !event.getTenantId().isBlank()
                && event.getProvider() != null && !event.getProvider().isBlank()
                && event.getMailboxEmail() != null && !event.getMailboxEmail().isBlank()) {
            optional = mailboxConnectionRepository.findByTenantIdAndProviderAndMailboxEmail(
                    event.getTenantId(),
                    event.getProvider(),
                    event.getMailboxEmail()
            );
        }

        if (optional.isEmpty()) {
            log.warn("[EMAIL_CHANNEL] No mailbox connection found for status event channelId={} tenantId={} provider={} mailboxEmail={}",
                    event.getChannelId(),
                    event.getTenantId(),
                    event.getProvider(),
                    event.getMailboxEmail());
            return;
        }

        MailboxConnection connection = optional.get();
        boolean nextActive = Boolean.TRUE.equals(event.getActive());

        if (nextActive) {
            mailboxOwnershipGuard.assertCanActivate(
                    event.getTenantId(),
                    event.getChannelId(),
                    event.getProvider(),
                    event.getMailboxEmail()
            );
        }
        connection.setChannelId(event.getChannelId());
        connection.setChannelActive(Boolean.TRUE.equals(event.getActive()));
        connection.setUpdatedAt(LocalDateTime.now());

        mailboxConnectionRepository.save(connection);

        log.info("[EMAIL_CHANNEL] Updated mailbox={} provider={} channelId={} active={}",
                connection.getMailboxEmail(),
                connection.getProvider(),
                connection.getChannelId(),
                connection.getChannelActive());
    }
}
