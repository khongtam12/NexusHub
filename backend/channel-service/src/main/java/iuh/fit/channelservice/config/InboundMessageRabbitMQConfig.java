package iuh.fit.channelservice.config;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class InboundMessageRabbitMQConfig {
    public static final String EXCHANGE = "channel.inbound.events";
    public static final String ROUTING_KEY = "inbound.message.created";

    @Bean
    public TopicExchange channelInboundEventsExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }
}
