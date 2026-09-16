package iuh.fit.notificationservice.listener;

import iuh.fit.notificationservice.config.RabbitMQConfig;
import iuh.fit.notificationservice.dto.event.EmailProcessingFailedEvent;
import iuh.fit.notificationservice.service.EmailAttachmentCleanupService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class EmailProcessingFailedListener {

    private final EmailAttachmentCleanupService cleanupService;

    @RabbitListener(
            queues = RabbitMQConfig.EMAIL_PROCESSING_FAILED_QUEUE
    )
    public void handle(EmailProcessingFailedEvent event) {
        if (event == null) {
            return;
        }

        log.warn(
                "[EMAIL_CLEANUP] Processing failure eventId={}, messageId={}, reason={}",
                event.getEventId(),
                event.getMessageId(),
                event.getReason()
        );

        cleanupService.cleanup(event.getStorageKeys());
    }
}
