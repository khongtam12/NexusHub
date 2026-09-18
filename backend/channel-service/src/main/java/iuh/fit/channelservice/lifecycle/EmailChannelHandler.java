package iuh.fit.channelservice.lifecycle;

import iuh.fit.channelservice.config.EmailChannelLifecycleRabbitConfig;
import iuh.fit.channelservice.dto.event.EmailChannelLifecycleEvent;
import iuh.fit.channelservice.exception.EmailChannelConflictException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Vòng đời kênh email phía channel-service: kiểm tra và chuẩn hoá config, chặn trùng
 * mailbox, và báo cho notification-service mỗi khi kênh được tạo hoặc đổi trạng thái.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class EmailChannelHandler implements ChannelLifecycleHandler {

    private static final String CREATED = "EMAIL_CHANNEL_CREATED";
    private static final String STATUS_CHANGED = "EMAIL_CHANNEL_STATUS_CHANGED";

    private final TenantChannelRepository tenantChannelRepository;
    private final RabbitTemplate rabbitTemplate;

    @Override
    public ChannelType type() {
        return ChannelType.EMAIL;
    }

    @Override
    public void validateAndNormalize(ChannelOperation op) {
        Map<String, Object> config = op.getConfig();
        if (op.isCreate()) {
            validateEmailConfig(config);
            config.putIfAbsent("mailboxEmail", config.get("email"));
            config.putIfAbsent("replyTo", config.get("email"));
            normalizeEmailConfig(config);
            assertMailboxNotUsedByAnotherChannel(config, null);
            return;
        }
        config.putIfAbsent("mailboxEmail", config.get("email"));
        config.putIfAbsent("replyTo", config.get("email"));
        validateEmailConfig(config);
        normalizeEmailConfig(config);

        if (op.isNextActive()) {
            assertMailboxNotUsedByAnotherActiveChannel(config, op.getChannel().getId());
        }
    }

    @Override
    public void afterCreateSaved(ChannelOperation op) {
        publishLifecycleEvent(op.getChannel(), CREATED, EmailChannelLifecycleRabbitConfig.CREATED_ROUTING_KEY);
    }

    @Override
    public void afterUpdateSaved(ChannelOperation op) {
        if (op.activeChanged()) {
            publishLifecycleEvent(op.getSavedChannel(), STATUS_CHANGED,
                    EmailChannelLifecycleRabbitConfig.STATUS_CHANGED_ROUTING_KEY);
        }
    }

    @Override
    public void beforeToggleSave(ChannelOperation op) {
        if (op.isNextActive()) {
            assertMailboxNotUsedByAnotherActiveChannel(op.getChannel().getConfig(), op.getChannel().getId());
        }
    }

    @Override
    public void afterToggleSaved(ChannelOperation op) {
        publishLifecycleEvent(op.getSavedChannel(), STATUS_CHANGED,
                EmailChannelLifecycleRabbitConfig.STATUS_CHANGED_ROUTING_KEY);
    }

    @Override
    public void afterDeleteSaved(ChannelOperation op) {
        publishLifecycleEvent(op.getSavedChannel(), STATUS_CHANGED,
                EmailChannelLifecycleRabbitConfig.STATUS_CHANGED_ROUTING_KEY);
    }

    // ---------------------------------------------------------------- helper

    public static String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        return email.trim().toLowerCase();
    }

    private void publishLifecycleEvent(TenantChannel channel, String eventType, String routingKey) {
        if (channel == null || channel.getChannelType() != ChannelType.EMAIL) {
            return;
        }

        EmailChannelLifecycleEvent event = EmailChannelLifecycleEvent.builder()
                .eventType(eventType)
                .tenantId(channel.getTenantId())
                .channelId(channel.getId())
                .provider(readString(channel.getConfig(), "mailProvider"))
                .mailboxEmail(readString(channel.getConfig(), "mailboxEmail"))
                .active(channel.isActive())
                .build();

        if (event.getProvider() == null || event.getProvider().isBlank()
                || event.getMailboxEmail() == null || event.getMailboxEmail().isBlank()) {
            log.warn("[EMAIL_CHANNEL] Skip lifecycle event because provider/mailboxEmail is missing channelId={} eventType={}",
                    channel.getId(),
                    eventType);
            return;
        }

        try {
            rabbitTemplate.convertAndSend(
                    EmailChannelLifecycleRabbitConfig.EXCHANGE,
                    routingKey,
                    event
            );

            log.info("[EMAIL_CHANNEL] Published lifecycle event type={} channelId={} tenantId={} provider={} mailboxEmail={} active={}",
                    event.getEventType(),
                    event.getChannelId(),
                    event.getTenantId(),
                    event.getProvider(),
                    event.getMailboxEmail(),
                    event.getActive());
        } catch (AmqpException ex) {
            // Do not delete a valid channel because RabbitMQ is temporarily unavailable.
            // A transactional outbox/retry worker should be added for guaranteed delivery.
            log.error("[EMAIL_CHANNEL] Could not publish lifecycle event channelId={} eventType={}",
                    channel.getId(),
                    eventType,
                    ex);
        }
    }

    private String readString(Map<String, Object> config, String key) {
        if (config == null || config.get(key) == null) {
            return null;
        }
        return String.valueOf(config.get(key));
    }

    private void normalizeEmailConfig(Map<String, Object> config) {
        String email = normalizeEmail(readString(config, "email"));
        String mailboxEmail = normalizeEmail(readString(config, "mailboxEmail"));
        String replyTo = normalizeEmail(readString(config, "replyTo"));

        if (email != null) {
            config.put("email", email);
        }
        if (mailboxEmail == null && email != null) {
            mailboxEmail = email;
        }
        if (mailboxEmail != null) {
            config.put("mailboxEmail", mailboxEmail);
        }
        if (replyTo == null && email != null) {
            replyTo = email;
        }
        if (replyTo != null) {
            config.put("replyTo", replyTo);
        }
    }

    private void assertMailboxNotUsedByAnotherActiveChannel(Map<String, Object> config, String excludeChannelId) {
        String mailboxEmail = resolveMailboxEmail(config);

        boolean alreadyActive = tenantChannelRepository.existsActiveEmailChannelByMailboxEmail(
                mailboxEmail,
                excludeChannelId
        );

        if (alreadyActive) {
            throw new EmailChannelConflictException(
                    "Mailbox email is already used by another active email channel"
            );
        }
    }

    private void assertMailboxNotUsedByAnotherChannel(Map<String, Object> config, String excludeChannelId) {
        String mailboxEmail = resolveMailboxEmail(config);

        boolean alreadyUsed = tenantChannelRepository.existsEmailChannelByMailboxEmail(
                mailboxEmail,
                excludeChannelId
        );

        if (alreadyUsed) {
            throw new EmailChannelConflictException(
                    "Mailbox email is already used by another email channel"
            );
        }
    }

    private String resolveMailboxEmail(Map<String, Object> config) {
        String mailboxEmail = normalizeEmail(readString(config, "mailboxEmail"));
        if (mailboxEmail == null || mailboxEmail.isBlank()) {
            mailboxEmail = normalizeEmail(readString(config, "email"));
        }

        if (mailboxEmail == null || mailboxEmail.isBlank()) {
            throw new IllegalArgumentException("Mailbox email is required");
        }

        return mailboxEmail;
    }

    private void validateEmailConfig(Map<String, Object> config) {
        if (config == null) {
            throw new IllegalArgumentException("Email config is required");
        }

        String email = normalizeEmail(asString(config.get("email")));
        String mailProvider = asString(config.get("mailProvider"));
        String targetInboxId = asString(config.get("targetInboxId"));
        String connectionStatus = asString(config.get("connectionStatus"));

        if (email == null || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("A valid mailbox email is required");
        }
        if (mailProvider == null || mailProvider.isBlank()) {
            throw new IllegalArgumentException("Mail provider is required");
        }
        if (!("GMAIL".equalsIgnoreCase(mailProvider)
                || "MICROSOFT_GRAPH".equalsIgnoreCase(mailProvider)
                || "IMAP".equalsIgnoreCase(mailProvider))) {
            throw new IllegalArgumentException("Supported providers are GMAIL, MICROSOFT_GRAPH, and IMAP");
        }
        if (targetInboxId == null || targetInboxId.isBlank()) {
            throw new IllegalArgumentException("A Team Inbox is required for an email channel");
        }
        if (!"CONNECTED".equalsIgnoreCase(connectionStatus)) {
            throw new IllegalArgumentException("Mailbox must be connected before creating an email channel");
        }

        if ("IMAP".equalsIgnoreCase(mailProvider)) {
            String imapHost = asString(config.get("imapHost"));
            Integer imapPort = asInteger(config.get("imapPort"));
            String imapFolder = asString(config.get("imapFolder"));
            if (imapHost == null || imapHost.isBlank()) {
                throw new IllegalArgumentException("IMAP host is required");
            }
            if (imapPort == null || imapPort < 1 || imapPort > 65535) {
                throw new IllegalArgumentException("IMAP port must be between 1 and 65535");
            }
            if (imapFolder == null || imapFolder.isBlank()) {
                throw new IllegalArgumentException("IMAP folder is required");
            }
        }

        config.put("email", email);
    }

    private String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private Integer asInteger(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }
}
