package iuh.fit.notificationservice.provider;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class MailOAuthResult {
    private String tenantId;
    private String mailboxEmail;
    private String displayName;
    private String oauthProviderAccountId;
    private String encryptedAccessToken;
    private String encryptedRefreshToken;
    private LocalDateTime tokenExpiresAt;
    private String scopes;
    private String lastSyncCursor;
}
