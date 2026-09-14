package iuh.fit.notificationservice.email.outbound;

import iuh.fit.notificationservice.email.dto.OutboundEmailRequest;
import iuh.fit.notificationservice.email.dto.SendEmailResult;
import iuh.fit.notificationservice.model.MailboxConnection;

public interface EmailOutboundAdapter {

    boolean supports(String provider);

    SendEmailResult send(
            MailboxConnection connection,
            OutboundEmailRequest request
    );
}
