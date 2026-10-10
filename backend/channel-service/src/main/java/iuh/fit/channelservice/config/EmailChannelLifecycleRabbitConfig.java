package iuh.fit.channelservice.config;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EmailChannelLifecycleRabbitConfig {

    public static final String EXCHANGE = "email.channel.lifecycle.exchange";
    public static final String CREATED_ROUTING_KEY = "email.channel.created";
    public static final String STATUS_CHANGED_ROUTING_KEY = "email.channel.status.changed";

    @Bean
    public TopicExchange emailChannelLifecycleExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    /**
     * Không khai báo converter này là bean MessageConverter dùng chung: Spring Boot tự gắn
     * bean MessageConverter đang có trong context vào listener container factory mặc định,
     * và OutboundMessageListener.onMessage(String) lại cần payload thô (tự parse JSON bằng
     * ObjectMapper), không qua Jackson message converter. Từng để lộ ra ngoài như một @Bean
     * MessageConverter đã âm thầm làm hỏng mọi lượt gửi agent ra Telegram kể từ khi thêm
     * (JacksonJsonMessageConverter cố ép JSON object vào tham số String rồi ném
     * MismatchedInputException, tin bị đẩy thẳng vào dead-letter queue sau khi hết lượt thử).
     */
    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate rabbitTemplate = new RabbitTemplate(connectionFactory);
        rabbitTemplate.setMessageConverter(new JacksonJsonMessageConverter());
        // Mandatory makes RabbitMQ return messages that reached an exchange but matched no queue.
        // Inbound outbox must not mark those messages PUBLISHED.
        rabbitTemplate.setMandatory(true);
        return rabbitTemplate;
    }
}
