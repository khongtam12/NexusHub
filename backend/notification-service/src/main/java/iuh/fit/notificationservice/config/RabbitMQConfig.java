package iuh.fit.notificationservice.config;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String INVITATION_QUEUE = "tenant.invitations";

    /**
     * Khai báo queue "tenant.invitations" với durable = true:
     * - durable = true: Queue tồn tại kể cả khi RabbitMQ server restart.
     * - Spring sẽ tự động tạo queue này khi service khởi động nếu chưa có.
     */
    @Bean
    public Queue invitationQueue() {
        return new Queue(INVITATION_QUEUE, true);
    }

    /**
     * Cấu hình Message Converter để tự động serialize/deserialize
     * object Java <-> JSON khi gửi/nhận message qua RabbitMQ.
     */
    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
