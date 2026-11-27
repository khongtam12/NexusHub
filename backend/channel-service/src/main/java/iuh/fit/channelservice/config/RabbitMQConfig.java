package iuh.fit.channelservice.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String MESSAGE_EVENTS_EXCHANGE = "message.events";

    public static final String MESSAGE_CREATED_ROUTING_KEY = "message.created";
    public static final String MESSAGE_REACTION_CHANGED_ROUTING_KEY = "message.reaction_changed";

    public static final String TELEGRAM_OUTBOUND_QUEUE = "telegram.outbound";
    public static final String TELEGRAM_OUTBOUND_DLX = "telegram.outbound.dlx";
    public static final String TELEGRAM_OUTBOUND_DLQ = "telegram.outbound.dlq";
    public static final String CAMPAIGN_DELIVERY_FAILED_QUEUE = "channel.campaign-delivery-failed";

    @Bean
    public TopicExchange messageEventsExchange() {
        return new TopicExchange(MESSAGE_EVENTS_EXCHANGE, true, false);
    }

    @Bean
    public Queue telegramOutboundQueue() {
        return QueueBuilder.durable(TELEGRAM_OUTBOUND_QUEUE)
                .withArgument("x-dead-letter-exchange", TELEGRAM_OUTBOUND_DLX)
                .withArgument("x-dead-letter-routing-key", TELEGRAM_OUTBOUND_QUEUE)
                .build();
    }

    @Bean
    public Binding telegramOutboundBinding() {
        return BindingBuilder.bind(telegramOutboundQueue())
                .to(messageEventsExchange())
                .with(MESSAGE_CREATED_ROUTING_KEY);
    }

    @Bean
    public Binding reactionOutboundBinding() {
        return BindingBuilder.bind(telegramOutboundQueue())
                .to(messageEventsExchange())
                .with(MESSAGE_REACTION_CHANGED_ROUTING_KEY);
    }

    @Bean
    public DirectExchange telegramOutboundDlx() {
        return new DirectExchange(TELEGRAM_OUTBOUND_DLX);
    }

    @Bean
    public Queue campaignDeliveryFailedQueue() {
        return new Queue(CAMPAIGN_DELIVERY_FAILED_QUEUE, true);
    }

    @Bean
    public Queue telegramOutboundDlq() {
        return new Queue(TELEGRAM_OUTBOUND_DLQ, true);
    }

    @Bean
    public Binding telegramOutboundDlqBinding() {
        return BindingBuilder.bind(telegramOutboundDlq())
                .to(telegramOutboundDlx())
                .with(TELEGRAM_OUTBOUND_QUEUE);
    }
}
