package iuh.fit.notificationservice.listener;

import iuh.fit.notificationservice.dto.event.EmailOutboundEvent;
import iuh.fit.notificationservice.email.dto.OutboundEmailRequest;
import iuh.fit.notificationservice.email.dto.SendEmailResult;
import iuh.fit.notificationservice.email.outbound.EmailOutboundAdapter;
import iuh.fit.notificationservice.model.MailboxConnection;
import iuh.fit.notificationservice.repository.MailboxConnectionRepository;
import iuh.fit.notificationservice.service.EmailSentEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class EmailOutboundListenerAutoSubmittedTest {

    private final MailboxConnectionRepository repository = mock(MailboxConnectionRepository.class);
    private final EmailOutboundAdapter adapter = mock(EmailOutboundAdapter.class);
    private final EmailOutboundListener listener = new EmailOutboundListener(repository,
            mock(EmailSentEventPublisher.class), List.of(adapter));

    @BeforeEach
    void setUp() {
        MailboxConnection connection = MailboxConnection.builder()
                .id("mbx-1")
                .tenantId("t-1")
                .status("CONNECTED")
                .channelActive(true)
                .mailboxEmail("support@acme.test")
                .outboundProvider("SMTP")
                .build();
        when(repository.findById("mbx-1")).thenReturn(Optional.of(connection));
        when(adapter.supports(anyString())).thenReturn(true);
        when(adapter.send(any(), any())).thenReturn(SendEmailResult.success("<sent@acme.test>"));
    }

    private OutboundEmailRequest sendAs(String senderId) {
        listener.handle(EmailOutboundEvent.builder()
                .eventId("e-1")
                .tenantId("t-1")
                .mailboxConnectionId("mbx-1")
                .senderId(senderId)
                .to(List.of("lan@example.com"))
                .subject("Re: hỗ trợ")
                .textBody("Cảm ơn bạn")
                .build());
        ArgumentCaptor<OutboundEmailRequest> request = ArgumentCaptor.forClass(OutboundEmailRequest.class);
        verify(adapter).send(any(), request.capture());
        return request.getValue();
    }

    @Test
    void autoReplyIsMarkedAutoSubmitted() {
        assertThat(sendAs("system:auto-reply").isAutoSubmitted()).isTrue();
    }

    @Test
    void agentReplyIsNotMarkedAutoSubmitted() {
        assertThat(sendAs("agent-1").isAutoSubmitted()).isFalse();
    }
}
