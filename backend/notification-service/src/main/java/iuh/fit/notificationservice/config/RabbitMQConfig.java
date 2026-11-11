package iuh.fit.notificationservice.config;

import iuh.fit.notificationservice.dto.event.EmailProcessingFailedEvent;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

@Configuration
public class RabbitMQConfig {

    public static final String INVITATION_QUEUE = "tenant.invitations";
    public static final String OTP_QUEUE = "auth.otp";
    public static final String OWNER_CHANGED_QUEUE = "workspace.owner.changed";
    public static final String EMAIL_INBOUND_QUEUE  = "email.inbound";
    public static final String EMAIL_OUTBOUND_QUEUE = "email.outbound";
    public static final String EMAIL_PROCESSING_FAILED_QUEUE ="email.processing.failed";
    public static final String EMAIL_FAILED_QUEUE = "email.failed";

    @Bean public Queue emailInboundQueue()  { return new Queue(EMAIL_INBOUND_QUEUE, true); }
    @Bean public Queue emailOutboundQueue() { return new Queue(EMAIL_OUTBOUND_QUEUE, true); }
    /**
     * Khai báo queue "tenant.invitations" với durable = true
     */
    @Bean
    public Queue invitationQueue() {
        return new Queue(INVITATION_QUEUE, true);
    }

    /**
     * Khai báo queue "auth.otp" để tự động khởi tạo trên RabbitMQ
     */
    @Bean
    public Queue ownerChangedQueue() {
        return new Queue(OWNER_CHANGED_QUEUE, true);
    }

    @Bean
    public Queue otpQueue() {
        return new Queue(OTP_QUEUE, true);
    }

    /**
     * Cấu hình Message Converter để tự động serialize/deserialize
     * object Java <-> JSON khi gửi/nhận message qua RabbitMQ.
     */
    @Bean
    public MessageConverter jsonMessageConverter() {
        DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
        typeMapper.setTrustedPackages("*");
        typeMapper.setIdClassMapping(Map.of(
                "iuh.fit.conversationservice.dto.event.EmailProcessingFailedEvent",
                EmailProcessingFailedEvent.class,
                "iuh.fit.notificationservice.dto.event.EmailProcessingFailedEvent",
                EmailProcessingFailedEvent.class
        ));

        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter();
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }
    @Bean
    public Queue emailProcessingFailedQueue() {
        return new Queue(
                EMAIL_PROCESSING_FAILED_QUEUE,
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

    public static final String EMAIL_OUTBOUND_LISTENER_FACTORY = "emailOutboundListenerFactory";

    @Bean(EMAIL_OUTBOUND_LISTENER_FACTORY)
    public SimpleRabbitListenerContainerFactory emailOutboundListenerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer, ConnectionFactory connectionFactory,
            MessageRecoverer emailOutboundFailureRecoverer) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setDefaultRequeueRejected(false);
        factory.setAdviceChain(RetryInterceptorBuilder.stateless()
                .maxAttempts(3)
                .backOffOptions(2000, 2.0, 10000)
                .recoverer(emailOutboundFailureRecoverer)
                .build());
        return factory;
    }
}
