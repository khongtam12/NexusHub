package iuh.fit.notificationservice.service.impl;

import iuh.fit.notificationservice.config.MailOAuthProperties;
import iuh.fit.notificationservice.dto.request.StartMailboxConnectRequest;
import iuh.fit.notificationservice.dto.response.StartMailboxConnectResponse;
import iuh.fit.notificationservice.model.MailboxConnection;
import iuh.fit.notificationservice.provider.MailOAuthProvider;
import iuh.fit.notificationservice.provider.MailOAuthResult;
import iuh.fit.notificationservice.repository.MailboxConnectionRepository;
import iuh.fit.notificationservice.service.MailboxConnectService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MailboxConnectServiceImpl implements MailboxConnectService {
    private final MailboxConnectionRepository mailboxConnectionRepository;
    private final Map<String, MailOAuthProvider> providers;
    private final MailOAuthProperties properties;

    @Override
    public StartMailboxConnectResponse start(String provider, StartMailboxConnectRequest request) {
        MailOAuthProvider p=resolveProvider(provider);
       String redirectUri=getRedirectUri(provider);
        String state = request.getTenantId() + ":" + UUID.randomUUID();
        String authUrl=p.buildAuthorizationUrl(request.getTenantId(), redirectUri, state);
        System.out.println("authUrl:"+authUrl);
        return StartMailboxConnectResponse.builder()
                .provider(provider)
                .state(state)
                .authUrl(authUrl)
                .build();

    }

    @Override
    public void handleCallback(String provider, String code, String state) {
        System.out.println("provider:"+provider+",code:"+code+",state:"+state);
    String tenantId=parseTenantId(state);
    MailOAuthProvider p=resolveProvider(provider);
    String redirectUri=getRedirectUri(provider);
        MailOAuthResult result=p.exchangeCode(code, redirectUri);
        MailboxConnection con=MailboxConnection.builder()
                .tenantId(tenantId)
                .provider(provider)
                .mailboxEmail(result.getMailboxEmail())
                .displayName(result.getDisplayName())
                .status("CONNECTED")
                .encryptedAccessToken(result.getEncryptedAccessToken())
                .encryptedRefreshToken(result.getEncryptedRefreshToken())
                .tokenExpiresAt(result.getTokenExpiresAt())
                .scopes(result.getScopes())
                .oauthProviderAccountId(result.getOauthProviderAccountId())
                .lastSyncCursor(result.getLastSyncCursor())
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        mailboxConnectionRepository.save(con);
    }

    @Override
    public void disconnect(String mailboxId) {
        MailboxConnection con=mailboxConnectionRepository.findById(mailboxId)
                .orElseThrow(()->new IllegalArgumentException("Mailbox connection not found"));
        con.setStatus("DISCONNECTED");
        con.setUpdatedAt(LocalDateTime.now());
        mailboxConnectionRepository.save(con);
    }
    private String getRedirectUri(String provider) {
        if ("GMAIL".equalsIgnoreCase(provider)) {
            return properties.getGmail().getRedirectUri();
        }
        if ("MICROSOFT_GRAPH".equalsIgnoreCase(provider)) {
            return properties.getGraph().getRedirectUri();
        }
        throw new IllegalArgumentException("Unsupported provider: " + provider);
    }
    private MailOAuthProvider resolveProvider(String provider) {
        MailOAuthProvider p=providers.get(provider.toUpperCase());
        if(p==null) {
            throw new IllegalArgumentException("Unsupported provider: " + provider);
        }
        return p;
    }
    private String parseTenantId(String state) {
        if (state == null || !state.contains(":")) {
            throw new IllegalArgumentException("Invalid oauth state");
        }
        return state.substring(0, state.indexOf(':'));
    }

}

