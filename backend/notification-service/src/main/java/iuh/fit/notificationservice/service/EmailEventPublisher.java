package iuh.fit.notificationservice.service;

import iuh.fit.notificationservice.config.RabbitMQConfig;
import iuh.fit.notificationservice.dto.event.EmailInboundEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailEventPublisher {
    private final RabbitTemplate rabbitTemplate;

    public void publishInboundEvent(EmailInboundEvent event) {
        log.info("[EmailEventPublisher] from={} subject='{}' source={}",
                event.getFromAddress(), event.getSubject(), event.getAdapterSource());
        rabbitTemplate.convertAndSend(RabbitMQConfig.EMAIL_INBOUND_QUEUE, event);
    }



}
