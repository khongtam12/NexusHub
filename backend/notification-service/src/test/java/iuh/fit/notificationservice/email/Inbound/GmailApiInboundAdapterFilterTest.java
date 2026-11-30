package iuh.fit.notificationservice.email.Inbound;

import iuh.fit.notificationservice.config.MailOAuthProperties;
import iuh.fit.notificationservice.email.GmailApiClient;
import iuh.fit.notificationservice.email.GmailAttachmentProcessor;
import iuh.fit.notificationservice.email.dto.GmailHistoryMessageAdded;
import iuh.fit.notificationservice.email.dto.GmailHistoryRecord;
import iuh.fit.notificationservice.email.dto.GmailHistoryResponse;
import iuh.fit.notificationservice.email.dto.GmailMessage;
import iuh.fit.notificationservice.email.dto.GmailMessageResponse;
import iuh.fit.notificationservice.email.dto.GmailProfileResponse;
import iuh.fit.notificationservice.email.filter.EmailFilterDecision;
import iuh.fit.notificationservice.email.filter.EmailInboundFilter;
import iuh.fit.notificationservice.model.MailboxConnection;
import iuh.fit.notificationservice.repository.GmailMessageDedupRepository;
import iuh.fit.notificationservice.repository.MailboxConnectionRepository;
import iuh.fit.notificationservice.service.EmailEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GmailApiInboundAdapterFilterTest {

    private final MailboxConnectionRepository repository = mock(MailboxConnectionRepository.class);
    private final GmailMessageDedupRepository dedupRepository = mock(GmailMessageDedupRepository.class);
    private final EmailEventPublisher publisher = mock(EmailEventPublisher.class);
    private final GmailApiClient gmailApiClient = mock(GmailApiClient.class);
    private final GmailAttachmentProcessor attachmentProcessor = mock(GmailAttachmentProcessor.class);
    private final EmailInboundFilter filter = mock(EmailInboundFilter.class);
    private final GmailApiInboundAdapter adapter = new GmailApiInboundAdapter(repository, dedupRepository, publisher,
            gmailApiClient, mock(MailOAuthProperties.class), attachmentProcessor, filter);

    private MailboxConnection connection;

    @BeforeEach
    void setUp() {
        connection = MailboxConnection.builder()
                .id("mbx-1")
                .tenantId("t-1")
                .provider("GMAIL")
                .status("CONNECTED")
                .mailboxEmail("support@acme.test")
                .encryptedAccessToken("token")
                .tokenExpiresAt(LocalDateTime.now().plusHours(1))
                .lastSyncCursor("100")
                .build();

        GmailProfileResponse profile = new GmailProfileResponse();
        profile.setHistoryId(200L);
        when(gmailApiClient.getProfile("token")).thenReturn(profile);

        GmailMessage added = new GmailMessage();
        added.setId("m-1");
        GmailHistoryMessageAdded messageAdded = new GmailHistoryMessageAdded();
        messageAdded.setMessage(added);
        GmailHistoryRecord record = new GmailHistoryRecord();
        record.setMessagesAdded(List.of(messageAdded));
        GmailHistoryResponse history = new GmailHistoryResponse();
        history.setHistory(List.of(record));
        history.setHistoryId("200");
        when(gmailApiClient.getHistory("token", "100")).thenReturn(history);

        GmailMessageResponse.Header from = new GmailMessageResponse.Header();
        from.setName("From");
        from.setValue("Lan <lan@example.com>");
        GmailMessageResponse.Header autoSubmitted = new GmailMessageResponse.Header();
        autoSubmitted.setName("Auto-Submitted");
        autoSubmitted.setValue("auto-replied");
        GmailMessageResponse.Payload payload = new GmailMessageResponse.Payload();
        payload.setHeaders(List.of(from, autoSubmitted));
        GmailMessageResponse message = new GmailMessageResponse();
        message.setId("m-1");
        message.setPayload(payload);
        when(gmailApiClient.getMessage("token", "m-1")).thenReturn(message);
        when(attachmentProcessor.extractAndUpload(any(), any(), any())).thenReturn(List.of());
    }

    @Test
    void ignoredEmailIsDedupedButNotPublished() {
        when(filter.decide(any(java.util.function.Function.class), any())).thenAnswer(invocation -> {
            java.util.function.Function<String, String> headers = invocation.getArgument(0);
            return "auto-replied".equals(headers.apply("auto-submitted"))
                    ? EmailFilterDecision.IGNORE_AUTOMATED
                    : EmailFilterDecision.PROCESS;
        });

        adapter.sync(connection);

        verify(dedupRepository).insert(any(iuh.fit.notificationservice.model.GmailMessageDedup.class));
        verify(publisher, never()).publishInboundEvent(any());
    }

    @Test
    void regularEmailIsPublished() {
        when(filter.decide(any(java.util.function.Function.class), any())).thenReturn(EmailFilterDecision.PROCESS);

        adapter.sync(connection);

        verify(publisher).publishInboundEvent(any());
    }
}
