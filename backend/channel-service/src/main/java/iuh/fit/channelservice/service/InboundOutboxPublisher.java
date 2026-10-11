package iuh.fit.channelservice.service;

import iuh.fit.channelservice.config.InboundMessageRabbitMQConfig;
import iuh.fit.channelservice.model.*;
import iuh.fit.channelservice.repository.ChannelInboundOutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class InboundOutboxPublisher {

    private static final int MAX_RETRIES = 8;
    private final ChannelInboundOutboxRepository repository;
    private final RabbitTemplate rabbitTemplate;

    @Scheduled(fixedDelayString = "${channel.inbound.outbox.publish-interval-ms:1000}")
    @Transactional
    public void publishReady() {
        List<ChannelInboundOutbox> records = repository.lockReady(
                List.of(ChannelInboundOutboxStatus.PENDING, ChannelInboundOutboxStatus.RETRY_SCHEDULED),
                Instant.now(), PageRequest.of(0, 100));
        for (ChannelInboundOutbox record : records)
            publish(record);
    }

    private void publish(ChannelInboundOutbox record) {
        try {
            CorrelationData correlation = new CorrelationData(record.getId());
            Message message = MessageBuilder.withBody(record.getPayloadJson().getBytes(StandardCharsets.UTF_8))
                    .setContentType(MessageProperties.CONTENT_TYPE_JSON).setMessageId(record.getId())
                    .setHeader("x-inbound-provider", record.getProvider()).build();
            rabbitTemplate.send(InboundMessageRabbitMQConfig.EXCHANGE, routingKey(record),
                    message, correlation);
            CorrelationData.Confirm confirm = correlation.getFuture().get(5, java.util.concurrent.TimeUnit.SECONDS);
            if (!confirm.isAck())
                throw new IllegalStateException(confirm.getReason());
            if (correlation.getReturned() != null)
                throw new IllegalStateException("Inbound event was not routed to any queue");
            record.setStatus(ChannelInboundOutboxStatus.PUBLISHED);
            record.setPublishedAt(Instant.now());
            record.setLastError(null);
        } catch (Exception ex) {
            int attempt = record.getRetryCount() + 1;
            record.setRetryCount(attempt);
            record.setStatus(attempt >= MAX_RETRIES ? ChannelInboundOutboxStatus.DEAD
                    : ChannelInboundOutboxStatus.RETRY_SCHEDULED);
            record.setNextRetryAt(Instant.now().plusSeconds(Math.min(1800, 10L * (1L << Math.min(7, attempt - 1)))));
            record.setLastError(abbreviate(ex.getMessage()));
            log.warn("Could not publish inbound outbox id={} attempt={}: {}", record.getId(), attempt, ex.getMessage());
        }
    }

    private String abbreviate(String text) {
        return text == null ? "Unknown error" : text.substring(0, Math.min(1000, text.length()));
    }

    private String routingKey(ChannelInboundOutbox record) {
        return record.getEventType() == ChannelInboundOutboxEventType.REACTION_CHANGED
                ? InboundMessageRabbitMQConfig.REACTION_ROUTING_KEY
                : InboundMessageRabbitMQConfig.ROUTING_KEY;
    }
}
