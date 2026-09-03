package iuh.fit.conversationservice.config;

import iuh.fit.conversationservice.dto.event.ContactMergedEvent;
import iuh.fit.conversationservice.dto.event.EmailInboundEvent;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;


@Configuration
public class RabbitMQConfig {

    @Bean
    public MessageConverter jsonMessageConverter() {
        DefaultJacksonJavaTypeMapper typeMapper = new DefaultJacksonJavaTypeMapper();
        typeMapper.setIdClassMapping(Map.of(
                "iuh.fit.contactservice.event.ContactMergedEvent", ContactMergedEvent.class,
                "iuh.fit.notificationservice.dto.event.EmailInboundEvent;", EmailInboundEvent.class
        ));

        JacksonJsonMessageConverter converter = new JacksonJsonMessageConverter();
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }

}
