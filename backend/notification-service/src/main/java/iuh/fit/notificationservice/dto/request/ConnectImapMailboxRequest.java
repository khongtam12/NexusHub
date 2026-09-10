package iuh.fit.notificationservice.dto.request;

import lombok.Data;

@Data
public class ConnectImapMailboxRequest {
    private String tenantId;
    private String mailboxEmail;
    private String displayName;

    private String imapHost;
    private Integer imapPort;
    private String imapUsername;
    private String imapPassword;
    private String imapFolder;
    private Boolean imapSslEnabled;
}
