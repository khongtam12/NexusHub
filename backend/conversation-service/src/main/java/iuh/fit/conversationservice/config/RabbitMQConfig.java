package iuh.fit.conversationservice.config;

import iuh.fit.conversationservice.dto.event.ContactMergedEvent;
import iuh.fit.conversationservice.dto.event.EmailInboundEvent;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

@Configuration
public class RabbitMQConfig {
    public static final String EMAIL_SAVE_TOPIC = "message:email-save-topic";

    @Bean
    public Queue emailSaveQueue() {
        return new Queue(EMAIL_SAVE_TOPIC, true);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        DefaultJacksonJavaTypeMapper typeMapper = new DefaultJacksonJavaTypeMapper();
        typeMapper.setIdClassMapping(Map.of(
                "iuh.fit.contactservice.event.ContactMergedEvent", ContactMergedEvent.class,
                "iuh.fit.notificationservice.dto.event.EmailInboundEvent", EmailInboundEvent.class));

        JacksonJsonMessageConverter converter = new JacksonJsonMessageConverter();
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }

    @Bean
    public Queue emailInboundQueue() {
        return new Queue("email.inbound", true);
    }

}
