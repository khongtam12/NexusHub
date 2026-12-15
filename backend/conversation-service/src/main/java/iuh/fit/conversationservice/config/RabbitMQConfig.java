package iuh.fit.conversationservice.config;

import iuh.fit.conversationservice.dto.event.CampaignDeliveryFailedEvent;
import iuh.fit.conversationservice.dto.event.ContactMergedEvent;
import iuh.fit.conversationservice.dto.event.EmailInboundEvent;
import iuh.fit.conversationservice.dto.event.EmailProcessingFailedEvent;
import iuh.fit.conversationservice.dto.event.EmailSendFailedEvent;
import iuh.fit.conversationservice.dto.event.EmailSentEvent;
import iuh.fit.conversationservice.dto.event.SubscriptionEntitlementChangedEvent;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

@Configuration
public class RabbitMQConfig {
    public static final String EMAIL_SAVE_TOPIC = "message:email-save-topic";
    public static final String EMAIL_PROCESSING_FAILED_QUEUE = "email.processing.failed";
    public static final String EMAIL_OUTBOUND_QUEUE = "email.outbound";
    public static final String EMAIL_FAILED_QUEUE = "email.failed";
    public static final String CAMPAIGN_DELIVERY_FAILED_QUEUE = "channel.campaign-delivery-failed";
    public static final String EMAIL_OUTBOUND_SAVE_QUEUE =
            "message:email-outbound-save-topic";
    @Bean
    public Queue emailSaveQueue() {
        return new Queue(EMAIL_SAVE_TOPIC, true);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
        typeMapper.setIdClassMapping(Map.of(
                "iuh.fit.contactservice.event.ContactMergedEvent", ContactMergedEvent.class,
                "iuh.fit.notificationservice.dto.event.EmailInboundEvent", EmailInboundEvent.class,
                "iuh.fit.notificationservice.dto.event.EmailProcessingFailedEvent", EmailProcessingFailedEvent.class,
                "iuh.fit.notificationservice.dto.event.EmailSentEvent", EmailSentEvent.class,
                "iuh.fit.notificationservice.dto.event.EmailSendFailedEvent", EmailSendFailedEvent.class,
                "iuh.fit.channelservice.dto.event.CampaignDeliveryFailedEvent", CampaignDeliveryFailedEvent.class,
                "iuh.fit.workspaceservice.event.SubscriptionEntitlementChangedEvent", SubscriptionEntitlementChangedEvent.class
        ));

        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter();
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }

    @Bean
    public Queue emailInboundQueue() {

        return new Queue("email.inbound", true);
    }
    @Bean
    public Queue emailProcessingFailedQueue() {
        return new Queue(
                EMAIL_PROCESSING_FAILED_QUEUE,
                true
        );
    }
    @Bean
    public Queue emailOutboundQueue() {
        return new Queue(
                EMAIL_OUTBOUND_QUEUE,
                true
        );
    }
    @Bean
    public Queue emailSentQueue() {
        return new Queue("email.sent", true);
    }

    @Bean
    public Queue emailFailedQueue() {
        return new Queue(EMAIL_FAILED_QUEUE, true);
    }

    @Bean
    public Queue campaignDeliveryFailedQueue() {
        return new Queue(CAMPAIGN_DELIVERY_FAILED_QUEUE, true);
    }

    @Bean
    public Queue emailOutboundSaveQueue() {
        return new Queue(EMAIL_OUTBOUND_SAVE_QUEUE, true);
    }
}
