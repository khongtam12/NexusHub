package iuh.fit.notificationservice.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class EmailOutboundListenerFactoryTest {

    @Test
    void emailOutboundFactoryRetriesBoundedly() {
        SimpleRabbitListenerContainerFactory factory = new RabbitMQConfig().emailOutboundListenerFactory(
                mock(SimpleRabbitListenerContainerFactoryConfigurer.class), mock(ConnectionFactory.class),
                mock(MessageRecoverer.class));

        assertThat(factory.getAdviceChain()).hasSize(1);
    }
}
