package iuh.fit.notificationservice.config;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String INVITATION_QUEUE = "tenant.invitations";
    public static final String OTP_QUEUE = "auth.otp";
    public static final String EMAIL_INBOUND_QUEUE  = "email.inbound";
    public static final String EMAIL_OUTBOUND_QUEUE = "email.outbound";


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
    public Queue otpQueue() {
        return new Queue(OTP_QUEUE, true);
    }

    /**
     * Cấu hình Message Converter để tự động serialize/deserialize
     * object Java <-> JSON khi gửi/nhận message qua RabbitMQ.
     */
    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
