package iuh.fit.workspaceservice.config;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SubscriptionEventsConfig {
    public static final String EXCHANGE = "subscription.events";
    public static final String ENTITLEMENTS_CHANGED = "subscription.entitlements.changed";

    @Bean
    public TopicExchange subscriptionEventsExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    public MessageConverter subscriptionEventsMessageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
