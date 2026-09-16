package iuh.fit.notificationservice.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ConnectImapMailboxRequest {

    @NotBlank
    private String tenantId;

    @NotBlank
    @Email
    private String mailboxEmail;

    private String displayName;

    @NotBlank
    private String imapHost;

    @NotNull
    private Integer imapPort;

    @NotBlank
    private String imapUsername;

    @NotBlank
    private String imapPassword;

    private String imapFolder = "INBOX";
    private Boolean imapSslEnabled = true;

    @NotBlank
    private String smtpHost;

    @NotNull
    private Integer smtpPort;

    @NotBlank
    private String smtpUsername;

    @NotBlank
    private String smtpPassword;

    private Boolean smtpSslEnabled = false;
    private Boolean smtpStartTlsEnabled = true;
}
