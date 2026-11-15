package iuh.fit.conversationservice.config;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SubscriptionEntitlementEventsConfig {
    public static final String EXCHANGE = "subscription.events";
    public static final String ROUTING_KEY = "subscription.entitlements.changed";
    public static final String QUEUE = "conversation.subscription.entitlements";

    @Bean
    public TopicExchange subscriptionEventsExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    public Queue subscriptionEntitlementsQueue() {
        return QueueBuilder.durable(QUEUE).build();
    }

    @Bean
    public Binding subscriptionEntitlementsBinding() {
        return BindingBuilder.bind(subscriptionEntitlementsQueue()).to(subscriptionEventsExchange()).with(ROUTING_KEY);
    }
}
