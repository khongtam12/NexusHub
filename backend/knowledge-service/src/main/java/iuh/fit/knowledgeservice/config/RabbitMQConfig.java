package iuh.fit.knowledgeservice.config;

import iuh.fit.knowledgeservice.event.SubscriptionEntitlementChangedEvent;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

import java.util.Map;

/**
 * Khai bao topology cho queue "knowledge.content.changed" (bao gom
 * dead-letter exchange/queue), dung dung khuon RabbitMQConfig cua
 * taxonomy-service. knowledge-service la producer/owner cua queue nay;
 * ai-service se tu dang ky consumer (aio-pika, Python) tham chieu ten queue,
 * khong tu khai bao lai topology.
 *
 * 1 queue duy nhat, phan biet loai thay doi bang field "action" trong
 * payload (PUBLISHED/ARCHIVED/DELETED) -- da chot voi nguoi dung
 * (knowledge-epic2-ai-sync-plan-v0.1.md), khong tach 3 queue rieng vi chi co
 * dung 1 consumer (ai-service) can biet ca 3 loai.
 */
@Configuration
public class RabbitMQConfig {

    public static final String CONTENT_CHANGED_QUEUE = "knowledge.content.changed";
    public static final String CONTENT_CHANGED_DLX = "knowledge.content.changed.dlx";
    public static final String CONTENT_CHANGED_DLQ = "knowledge.content.changed.dlq";

    @Bean
    public Queue contentChangedQueue() {
        return QueueBuilder.durable(CONTENT_CHANGED_QUEUE)
                .withArgument("x-dead-letter-exchange", CONTENT_CHANGED_DLX)
                .withArgument("x-dead-letter-routing-key", CONTENT_CHANGED_QUEUE)
                .build();
    }

    @Bean
    public DirectExchange contentChangedDlx() {
        return new DirectExchange(CONTENT_CHANGED_DLX);
    }

    @Bean
    public Queue contentChangedDlq() {
        return new Queue(CONTENT_CHANGED_DLQ, true);
    }

    @Bean
    public Binding contentChangedDlqBinding() {
        return BindingBuilder.bind(contentChangedDlq())
                .to(contentChangedDlx())
                .with(CONTENT_CHANGED_QUEUE);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        DefaultJacksonJavaTypeMapper typeMapper = new DefaultJacksonJavaTypeMapper();
        typeMapper.setIdClassMapping(Map.of(
                "iuh.fit.workspaceservice.event.SubscriptionEntitlementChangedEvent",
                SubscriptionEntitlementChangedEvent.class));

        JacksonJsonMessageConverter converter = new JacksonJsonMessageConverter();
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void declareTopologyEagerly(ApplicationReadyEvent event) {
        event.getApplicationContext().getBean(AmqpAdmin.class).initialize();
    }
}
