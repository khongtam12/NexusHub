package iuh.fit.contactservice.config;

import iuh.fit.contactservice.dto.event.AttributeDefinitionDeletedEvent;
import iuh.fit.contactservice.dto.event.SubscriptionEntitlementChangedEvent;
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
 * Khai bao topology cho queue "contact.merged" - bao gom ca dead-letter
 * exchange/queue. Chi contact-service (producer/owner cua queue) khai bao
 * topology nay; conversation-service (consumer) chi tham chieu ten queue
 * qua @RabbitListener, khong tu khai bao lai Queue bean - vi RabbitMQ yeu
 * cau argument phai giong het nhau neu 2 noi cung khai bao 1 queue, khac
 * di se loi PRECONDITION_FAILED luc service khoi dong.
 *
 * Luu y quan trong: tu Spring AMQP 4.x, RabbitAdmin khong con tu dong
 * declare Queue/Exchange/Binding luc ApplicationContext refresh nua - no
 * chi declare khi ConnectionFactory mo ket noi DAU TIEN toi broker.
 * contact-service la producer thuan tuy (khong co @RabbitListener nao),
 * nen neu khong chu dong goi AmqpAdmin.initialize(), ket noi RabbitMQ dau
 * tien se khong bao gio xay ra -> topology (bao gom queue "contact.merged")
 * khong bao gio duoc tao tren broker, du service khoi dong "thanh cong"
 * binh thuong. Vi vay phai ep declare ngay khi app san sang.
 */
@Configuration
public class RabbitMQConfig {

    public static final String CONTACT_MERGED_QUEUE = "contact.merged";
    public static final String CONTACT_MERGED_DLX = "contact.merged.dlx";
    public static final String CONTACT_MERGED_DLQ = "contact.merged.dlq";

    @Bean
    public Queue contactMergedQueue() {
        return QueueBuilder.durable(CONTACT_MERGED_QUEUE)
                .withArgument("x-dead-letter-exchange", CONTACT_MERGED_DLX)
                .withArgument("x-dead-letter-routing-key", CONTACT_MERGED_QUEUE)
                .build();
    }

    @Bean
    public DirectExchange contactMergedDlx() {
        return new DirectExchange(CONTACT_MERGED_DLX);
    }

    @Bean
    public Queue contactMergedDlq() {
        return new Queue(CONTACT_MERGED_DLQ, true);
    }

    @Bean
    public Binding contactMergedDlqBinding() {
        return BindingBuilder.bind(contactMergedDlq()).to(contactMergedDlx()).with(CONTACT_MERGED_QUEUE);
    }

    /**
     * taxonomy-service goi AttributeDefinitionDeletedEvent voi __TypeId__ header
     * la FQCN ben phia no: "iuh.fit.taxonomyservice.event.AttributeDefinitionDeletedEvent".
     * contact-service khong co class do tren classpath (moi service co DTO event
     * rieng), nen anh xa tuong minh id do sang class noi bo cua contact-service -
     * dung pattern conversation-service da lam voi ContactMergedEvent. Mapping
     * nay chi anh huong chieu NHAN; chieu gui (publish ContactMergedEvent) van
     * tu ghi FQCN that cua object dang gui, khong doi hanh vi hien co.
     */
    @Bean
    public MessageConverter jsonMessageConverter() {
        DefaultJacksonJavaTypeMapper typeMapper = new DefaultJacksonJavaTypeMapper();
        typeMapper.setIdClassMapping(Map.of(
                "iuh.fit.taxonomyservice.event.AttributeDefinitionDeletedEvent",
                AttributeDefinitionDeletedEvent.class,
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
