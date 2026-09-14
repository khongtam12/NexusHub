package iuh.fit.notificationservice.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EmailChannelLifecycleRabbitConfig {

    public static final String EXCHANGE = "email.channel.lifecycle.exchange";
    public static final String QUEUE = "email.channel.lifecycle.notification.queue";
    public static final String CREATED_ROUTING_KEY = "email.channel.created";
    public static final String STATUS_CHANGED_ROUTING_KEY = "email.channel.status.changed";

    @Bean
    public TopicExchange emailChannelLifecycleExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    public Queue emailChannelLifecycleQueue() {
        return new Queue(QUEUE, true);
    }

    @Bean
    public Binding emailChannelCreatedBinding(
            Queue emailChannelLifecycleQueue,
            TopicExchange emailChannelLifecycleExchange
    ) {
        return BindingBuilder.bind(emailChannelLifecycleQueue)
                .to(emailChannelLifecycleExchange)
                .with(CREATED_ROUTING_KEY);
    }

    @Bean
    public Binding emailChannelStatusChangedBinding(
            Queue emailChannelLifecycleQueue,
            TopicExchange emailChannelLifecycleExchange
    ) {
        return BindingBuilder.bind(emailChannelLifecycleQueue)
                .to(emailChannelLifecycleExchange)
                .with(STATUS_CHANGED_ROUTING_KEY);
    }
}
