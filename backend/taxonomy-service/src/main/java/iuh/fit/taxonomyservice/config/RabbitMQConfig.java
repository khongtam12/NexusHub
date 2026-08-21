package iuh.fit.taxonomyservice.config;

import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

/**
 * Khai bao topology cho queue "taxonomy.attribute-definition.deleted" - bao gom ca
 * dead-letter exchange/queue. taxonomy-service la producer/owner cua queue nay;
 * cac service khac (vd contact-service o Giai doan 1) se tu dang ky @RabbitListener
 * tham chieu ten queue, khong tu khai bao lai Queue bean.
 *
 * Tu Spring AMQP 4.x, RabbitAdmin khong con tu dong declare Queue/Exchange/Binding luc
 * ApplicationContext refresh - chi declare khi ConnectionFactory mo ket noi DAU TIEN toi
 * broker. taxonomy-service la producer thuan tuy (chua co @RabbitListener nao o Giai doan 0),
 * nen phai ep declare ngay khi app san sang, dung pattern da co o contact-service.
 */
@Configuration
public class RabbitMQConfig {

    public static final String ATTRIBUTE_DEFINITION_DELETED_QUEUE = "taxonomy.attribute-definition.deleted";
    public static final String ATTRIBUTE_DEFINITION_DELETED_DLX = "taxonomy.attribute-definition.deleted.dlx";
    public static final String ATTRIBUTE_DEFINITION_DELETED_DLQ = "taxonomy.attribute-definition.deleted.dlq";

    @Bean
    public Queue attributeDefinitionDeletedQueue() {
        return QueueBuilder.durable(ATTRIBUTE_DEFINITION_DELETED_QUEUE)
                .withArgument("x-dead-letter-exchange", ATTRIBUTE_DEFINITION_DELETED_DLX)
                .withArgument("x-dead-letter-routing-key", ATTRIBUTE_DEFINITION_DELETED_QUEUE)
                .build();
    }

    @Bean
    public DirectExchange attributeDefinitionDeletedDlx() {
        return new DirectExchange(ATTRIBUTE_DEFINITION_DELETED_DLX);
    }

    @Bean
    public Queue attributeDefinitionDeletedDlq() {
        return new Queue(ATTRIBUTE_DEFINITION_DELETED_DLQ, true);
    }

    @Bean
    public Binding attributeDefinitionDeletedDlqBinding() {
        return BindingBuilder.bind(attributeDefinitionDeletedDlq())
                .to(attributeDefinitionDeletedDlx())
                .with(ATTRIBUTE_DEFINITION_DELETED_QUEUE);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void declareTopologyEagerly(ApplicationReadyEvent event) {
        event.getApplicationContext().getBean(AmqpAdmin.class).initialize();
    }
}
