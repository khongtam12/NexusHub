package iuh.fit.notificationservice.email;

import iuh.fit.notificationservice.model.MailboxConnection;

public interface MailboxInboundAdapter {
    boolean supports(String provider);
    void sync(MailboxConnection connection);
}
