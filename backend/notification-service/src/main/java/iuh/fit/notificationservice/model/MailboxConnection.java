package iuh.fit.notificationservice.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "mailbox_connections")
public class MailboxConnection {
    @Id
    private String id;

    private String tenantId;

    private String provider;

    private String mailboxEmail;

    private String displayName;

    private String status;

    private String encryptedAccessToken;

    private String encryptedRefreshToken;

    private LocalDateTime tokenExpiresAt;

    private String scopes;

    private String oauthProviderAccountId;

    private String lastSyncCursor;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private String imapHost;

    private Integer imapPort;

    private String imapUsername;

    private String encryptedImapPassword;

    private String imapFolder;

    private Boolean imapSslEnabled;

    private String channelId;

    private Boolean channelActive;

    private String inboundProvider;
    private String outboundProvider;

    private String smtpHost;
    private Integer smtpPort;
    private String smtpUsername;
    private String smtpPassword;
    private Boolean smtpSslEnabled;
    private Boolean smtpStartTlsEnabled;


}
