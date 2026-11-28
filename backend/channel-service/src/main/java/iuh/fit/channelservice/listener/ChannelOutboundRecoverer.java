package iuh.fit.channelservice.listener;

import iuh.fit.channelservice.client.MessageStatusNotifier;
import iuh.fit.channelservice.outbound.CampaignDeliveryReporter;
import iuh.fit.channelservice.outbound.CampaignFailureCode;
import iuh.fit.channelservice.dto.event.MessageCreatedEvent;
import iuh.fit.channelservice.service.ChannelDeliveryTracker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@Slf4j
public class ChannelOutboundRecoverer extends RejectAndDontRequeueRecoverer {

    private final ObjectMapper objectMapper;
    private final ChannelDeliveryTracker deliveryTracker;
    private final MessageStatusNotifier statusNotifier;
    private final CampaignDeliveryReporter campaignDeliveryReporter;

    @Override
    public void recover(Message message, Throwable cause) {
        MessageCreatedEvent event = eventOf(message);
        String messageId = event == null ? null : event.getMessageId() != null ? event.getMessageId() : event.getId();
        if (deliveryTracker.isTracked(messageId)) {
            log.error("Hết lượt thử gửi tin nhắn {} ra Telegram, chuyển sang dead-letter queue: {}",
                    messageId, cause.getMessage());
            statusNotifier.failed(messageId);
            campaignDeliveryReporter.failed(event, CampaignFailureCode.DELIVERY_FAILED, cause.getMessage());
        } else {
            log.error("Hết lượt thử xử lý sự kiện tin nhắn {}, chuyển sang dead-letter queue: {}",
                    messageId, cause.getMessage());
        }
        super.recover(message, cause);
    }

    private MessageCreatedEvent eventOf(Message message) {
        try {
            return objectMapper.readValue(message.getBody(), MessageCreatedEvent.class);
        } catch (Exception ex) {
            return null;
        }
    }
}
