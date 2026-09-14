package iuh.fit.notificationservice.email.Inbound;

import iuh.fit.notificationservice.model.MailboxConnection;

public interface MailboxInboundAdapter {
    boolean supports(String provider);
    void sync(MailboxConnection connection);
}
