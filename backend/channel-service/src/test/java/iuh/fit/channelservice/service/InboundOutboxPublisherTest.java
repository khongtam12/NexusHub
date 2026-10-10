package iuh.fit.channelservice.service;

import iuh.fit.channelservice.model.ChannelInboundOutbox;
import iuh.fit.channelservice.model.ChannelInboundOutboxStatus;
import iuh.fit.channelservice.repository.ChannelInboundOutboxRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InboundOutboxPublisherTest {

    @Mock
    private ChannelInboundOutboxRepository repository;
    @Mock
    private RabbitTemplate rabbitTemplate;
    @InjectMocks
    private InboundOutboxPublisher publisher;

    @Test
    void publishReady_marksRecordPublished_onlyAfterBrokerConfirm() {
        ChannelInboundOutbox event = event(ChannelInboundOutboxStatus.PENDING, 0);
        when(repository.lockReady(anyList(), any(), any())).thenReturn(List.of(event));
        confirmBrokerAcceptsMessage();

        publisher.publishReady();

        assertThat(event.getStatus()).isEqualTo(ChannelInboundOutboxStatus.PUBLISHED);
        assertThat(event.getPublishedAt()).isNotNull();
        assertThat(event.getLastError()).isNull();
    }

    @Test
    void publishReady_schedulesRetry_whenBrokerNacksMessage() {
        ChannelInboundOutbox event = event(ChannelInboundOutboxStatus.PENDING, 0);
        when(repository.lockReady(anyList(), any(), any())).thenReturn(List.of(event));
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(false, "exchange unavailable"));
            return null;
        }).when(rabbitTemplate).send(anyString(), anyString(), any(), ArgumentMatchers.<CorrelationData>any());

        publisher.publishReady();

        assertThat(event.getStatus()).isEqualTo(ChannelInboundOutboxStatus.RETRY_SCHEDULED);
        assertThat(event.getRetryCount()).isEqualTo(1);
        assertThat(event.getNextRetryAt()).isNotNull();
        assertThat(event.getLastError()).contains("exchange unavailable");
    }

    @Test
    void publishReady_marksRecordDead_afterEightFailedAttempts() {
        ChannelInboundOutbox event = event(ChannelInboundOutboxStatus.RETRY_SCHEDULED, 7);
        when(repository.lockReady(anyList(), any(), any())).thenReturn(List.of(event));
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(false, "exchange unavailable"));
            return null;
        }).when(rabbitTemplate).send(anyString(), anyString(), any(), ArgumentMatchers.<CorrelationData>any());

        publisher.publishReady();

        assertThat(event.getStatus()).isEqualTo(ChannelInboundOutboxStatus.DEAD);
        assertThat(event.getRetryCount()).isEqualTo(8);
        verify(rabbitTemplate).send(anyString(), anyString(), any(), ArgumentMatchers.<CorrelationData>any());
    }

    private void confirmBrokerAcceptsMessage() {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).send(anyString(), anyString(), any(), ArgumentMatchers.<CorrelationData>any());
    }

    private ChannelInboundOutbox event(ChannelInboundOutboxStatus status, int retryCount) {
        return ChannelInboundOutbox.builder()
                .id("outbox-1")
                .provider("FACEBOOK")
                .channelId("channel-1")
                .externalEventId("mid-1")
                .payloadJson("{\"content\":\"hello\"}")
                .status(status)
                .retryCount(retryCount)
                .build();
    }
}
