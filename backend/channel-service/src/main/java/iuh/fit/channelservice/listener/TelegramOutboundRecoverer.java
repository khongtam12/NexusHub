package iuh.fit.channelservice.listener;

import iuh.fit.channelservice.client.MessageStatusNotifier;
import iuh.fit.channelservice.dto.event.MessageCreatedEvent;
import iuh.fit.channelservice.service.TelegramDeliveryTracker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@Slf4j
public class TelegramOutboundRecoverer extends RejectAndDontRequeueRecoverer {

    private final ObjectMapper objectMapper;
    private final TelegramDeliveryTracker deliveryTracker;
    private final MessageStatusNotifier statusNotifier;

    @Override
    public void recover(Message message, Throwable cause) {
        String messageId = messageIdOf(message);
        if (deliveryTracker.isTracked(messageId)) {
            log.error("Hết lượt thử gửi tin nhắn {} ra Telegram, chuyển sang dead-letter queue: {}",
                    messageId, cause.getMessage());
            statusNotifier.failed(messageId);
        } else {
            log.error("Hết lượt thử xử lý sự kiện tin nhắn {}, chuyển sang dead-letter queue: {}",
                    messageId, cause.getMessage());
        }
        super.recover(message, cause);
    }

    private String messageIdOf(Message message) {
        try {
            MessageCreatedEvent event = objectMapper.readValue(message.getBody(), MessageCreatedEvent.class);
            return event.getMessageId() != null ? event.getMessageId() : event.getId();
        } catch (Exception ex) {
            return null;
        }
    }
}
