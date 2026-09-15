package iuh.fit.channelservice.listener;

import iuh.fit.channelservice.client.MessageStatusNotifier;
import iuh.fit.channelservice.service.TelegramDeliveryTracker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TelegramOutboundRecovererTest {

    @Mock
    private TelegramDeliveryTracker deliveryTracker;
    @Mock
    private MessageStatusNotifier statusNotifier;

    private TelegramOutboundRecoverer recoverer() {
        return new TelegramOutboundRecoverer(JsonMapper.builder().build(), deliveryTracker, statusNotifier);
    }

    private Message message() {
        byte[] body = "{\"messageId\":\"m1\",\"conversationId\":\"c1\"}".getBytes(StandardCharsets.UTF_8);
        return new Message(body, new MessageProperties());
    }

    @Test
    void hetLuotThuVoiTinTelegram_thiBaoAgentVaVanDayVaoDeadLetterQueue() {
        when(deliveryTracker.isTracked("m1")).thenReturn(true);

        assertThatThrownBy(() -> recoverer().recover(message(), new RuntimeException("Telegram down")))
                .hasCauseInstanceOf(AmqpRejectAndDontRequeueException.class);

        verify(statusNotifier).failed("m1");
    }

    @Test
    void hetLuotThuTruocKhiBietLaTinTelegram_thiKhongBaoAgent() {
        when(deliveryTracker.isTracked("m1")).thenReturn(false);

        assertThatThrownBy(() -> recoverer().recover(message(), new RuntimeException("conversation-service chết")))
                .hasCauseInstanceOf(AmqpRejectAndDontRequeueException.class);

        verify(statusNotifier, never()).failed(anyString());
    }
}
