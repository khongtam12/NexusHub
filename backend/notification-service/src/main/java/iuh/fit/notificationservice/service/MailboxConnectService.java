package iuh.fit.notificationservice.service;

import iuh.fit.notificationservice.dto.request.ConnectImapMailboxRequest;
import iuh.fit.notificationservice.dto.request.StartMailboxConnectRequest;
import iuh.fit.notificationservice.dto.response.StartMailboxConnectResponse;

public interface MailboxConnectService {
    StartMailboxConnectResponse start(String provider, StartMailboxConnectRequest request);
    void handleCallback(String provider, String code, String state);
    void disconnect(String mailboxId);
    void connectImap(ConnectImapMailboxRequest request);
}
