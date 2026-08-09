package iuh.fit.conversationservice.config;

import iuh.fit.conversationservice.dto.event.ContactMergedEvent;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

/**
 * contact-service goi ContactMergedEvent voi __TypeId__ header la FQCN ben
 * phia no: "iuh.fit.contactservice.event.ContactMergedEvent". conversation-
 * service khong co class do tren classpath (moi service co DTO event rieng,
 * khong dung chung 1 jar) nen JacksonJsonMessageConverter mac dinh khong
 * resolve duoc type -> rot ve byte[] tho, listener nhan ContactMergedEvent
 * lam tham so se bi MessageConversionException. Anh xa tuong minh id do
 * sang class noi bo cua conversation-service de tranh phai trust ca package
 * cua contact-service (an toan hon setTrustedPackages("iuh.fit.contactservice.*")).
 */
@Configuration
public class RabbitMQConfig {

    @Bean
    public MessageConverter jsonMessageConverter() {
        DefaultJacksonJavaTypeMapper typeMapper = new DefaultJacksonJavaTypeMapper();
        typeMapper.setIdClassMapping(Map.of(
                "iuh.fit.contactservice.event.ContactMergedEvent", ContactMergedEvent.class));

        JacksonJsonMessageConverter converter = new JacksonJsonMessageConverter();
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }
}
