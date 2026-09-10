package iuh.fit.notificationservice.email;

import iuh.fit.notificationservice.model.MailboxConnection;
import iuh.fit.notificationservice.repository.MailboxConnectionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
//@ConditionalOnProperty(name = "email.inbound.strategy", havingValue = "GMAIL_API")
@RequiredArgsConstructor
@Slf4j
public class MailboxPollScheduler {

    private final MailboxConnectionRepository repository;
//    private final GmailApiInboundAdapter gmailAdapter;
    private  final List<MailboxInboundAdapter> adapters;

    @Scheduled(fixedDelayString = "${email.poll-interval-ms:30000}")
    public void poll() {
        List<MailboxConnection> connections = repository.findByStatusAndChannelActive("CONNECTED", true);
        if (connections.isEmpty()) {
            return;
        }

        for (MailboxConnection connection : connections) {
            dispatch(connection);
        }
    }
    private void dispatch(MailboxConnection connection) {
        if (connection == null || connection.getProvider() == null) {
            return;
        }

        for (MailboxInboundAdapter adapter : adapters) {
            if (adapter.supports(connection.getProvider())) {
                adapter.sync(connection);
                return;
            }
        }

        log.warn("[MAILBOX] No adapter found for provider={} mailbox={}",
                connection.getProvider(),
                connection.getMailboxEmail());
    }
}
