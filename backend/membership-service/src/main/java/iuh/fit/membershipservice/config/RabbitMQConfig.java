package iuh.fit.membershipservice.config;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String INVITATION_QUEUE = "tenant.invitations";
    public static final String OWNER_CHANGED_QUEUE = "workspace.owner.changed";

    /**
     * Khai báo queue "tenant.invitations" với durable = true.
     * Khi Publisher (membership-service) khởi động, queue sẽ được tạo
     * tự động nếu chưa tồn tại trên RabbitMQ server.
     */
    @Bean
    public Queue invitationQueue() {
        return new Queue(INVITATION_QUEUE, true);
    }

    @Bean
    public Queue ownerChangedQueue() {
        return new Queue(OWNER_CHANGED_QUEUE, true);
    }

    /**
     * Cấu hình Message Converter để tự động serialize object Java -> JSON
     * khi gửi message qua RabbitMQ.
     */
    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
