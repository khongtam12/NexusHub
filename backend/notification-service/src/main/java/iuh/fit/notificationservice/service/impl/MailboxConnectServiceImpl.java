package iuh.fit.notificationservice.service.impl;

import iuh.fit.notificationservice.config.MailOAuthProperties;
import iuh.fit.notificationservice.dto.request.ConnectImapMailboxRequest;
import iuh.fit.notificationservice.dto.request.StartMailboxConnectRequest;
import iuh.fit.notificationservice.dto.response.StartMailboxConnectResponse;
import iuh.fit.notificationservice.exception.MailboxAlreadyConnectedException;
import iuh.fit.notificationservice.model.MailboxConnection;
import iuh.fit.notificationservice.provider.MailOAuthProvider;
import iuh.fit.notificationservice.provider.MailOAuthResult;
import iuh.fit.notificationservice.repository.MailboxConnectionRepository;
import iuh.fit.notificationservice.service.MailboxConnectService;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Folder;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Store;
import lombok.RequiredArgsConstructor;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Properties;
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
        String mailboxEmail = normalizeEmail(result.getMailboxEmail());
        assertMailboxCanConnect(mailboxEmail);

        MailboxConnection con = mailboxConnectionRepository
                .findFirstByTenantIdAndProviderAndMailboxEmailIgnoreCaseOrderByCreatedAtAsc(
                        tenantId,
                        provider,
                        mailboxEmail
                )
                .orElseGet(MailboxConnection::new);

        if (con.getCreatedAt() == null) {
            con.setCreatedAt(LocalDateTime.now());
        }
        con.setTenantId(tenantId);
        con.setProvider(provider);
        con.setMailboxEmail(mailboxEmail);
        con.setDisplayName(result.getDisplayName());
        con.setStatus("CONNECTED");
        con.setEncryptedAccessToken(result.getEncryptedAccessToken());
        con.setEncryptedRefreshToken(result.getEncryptedRefreshToken());
        con.setTokenExpiresAt(result.getTokenExpiresAt());
        con.setScopes(result.getScopes());
        con.setOauthProviderAccountId(result.getOauthProviderAccountId());
        con.setLastSyncCursor(result.getLastSyncCursor());
        con.setUpdatedAt(LocalDateTime.now());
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

    @Override
    public void connectImap(ConnectImapMailboxRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("IMAP request is null");
        }
        if (request.getTenantId() == null || request.getTenantId().isBlank()) {
            throw new IllegalArgumentException("tenantId is required");
        }
        if (request.getMailboxEmail() == null || request.getMailboxEmail().isBlank()) {
            throw new IllegalArgumentException("mailboxEmail is required");
        }
        assertMailboxCanConnect(request.getMailboxEmail());

        if (request.getImapHost() == null || request.getImapHost().isBlank()) {
            throw new IllegalArgumentException("imapHost is required");
        }
        if (request.getImapPassword() == null || request.getImapPassword().isBlank()) {
            throw new IllegalArgumentException("imapPassword is required");
        }
        String mailboxEmail = normalizeEmail(request.getMailboxEmail());
        String imapHost = request.getImapHost().trim();
        int imapPort = request.getImapPort() != null ? request.getImapPort() : 993;
        String imapUsername = firstNonBlank(request.getImapUsername(), mailboxEmail);
        String imapPassword = normalizeMailboxPassword(imapHost, request.getImapPassword());
        String imapFolder = firstNonBlank(request.getImapFolder(), "INBOX");
        boolean imapSslEnabled = request.getImapSslEnabled() == null || request.getImapSslEnabled();
        String smtpHost = firstNonBlank(request.getSmtpHost(), null);
        Integer smtpPort = request.getSmtpPort();
        String smtpUsername = firstNonBlank(request.getSmtpUsername(), mailboxEmail);
        String smtpPassword = normalizeMailboxPassword(smtpHost, request.getSmtpPassword());
        boolean smtpSslEnabled = Boolean.TRUE.equals(request.getSmtpSslEnabled());
        boolean smtpStartTlsEnabled = request.getSmtpStartTlsEnabled() == null || request.getSmtpStartTlsEnabled();

        if (smtpHost == null) {
            throw new IllegalArgumentException("smtpHost is required");
        }
        if (smtpPort == null || smtpPort < 1 || smtpPort > 65535) {
            throw new IllegalArgumentException("smtpPort must be between 1 and 65535");
        }
        if (smtpPassword == null || smtpPassword.isBlank()) {
            throw new IllegalArgumentException("smtpPassword is required");
        }

        verifyImapCredentials(
                imapHost,
                imapPort,
                imapUsername,
                imapPassword,
                imapFolder,
                imapSslEnabled
        );
        verifySmtpCredentials(
                smtpHost,
                smtpPort,
                smtpUsername,
                smtpPassword,
                smtpSslEnabled,
                smtpStartTlsEnabled
        );

        MailboxConnection connection = mailboxConnectionRepository
                .findFirstByTenantIdAndProviderAndMailboxEmailIgnoreCaseOrderByCreatedAtAsc(
                        request.getTenantId(),
                        "IMAP",
                        mailboxEmail
                )
                .orElseGet(MailboxConnection::new);

        if (connection.getCreatedAt() == null) {
            connection.setCreatedAt(LocalDateTime.now());
        }
        connection.setTenantId(request.getTenantId());
        connection.setProvider("IMAP");
        connection.setMailboxEmail(mailboxEmail);
        connection.setDisplayName(request.getDisplayName());
        connection.setStatus("CONNECTED");
        connection.setImapHost(imapHost);
        connection.setImapPort(imapPort);
        connection.setImapUsername(imapUsername);
        connection.setEncryptedImapPassword(encryptOrPassThrough(imapPassword));
        connection.setImapFolder(imapFolder);
        connection.setImapSslEnabled(imapSslEnabled);
        connection.setOutboundProvider("SMTP");
        connection.setSmtpHost(smtpHost);
        connection.setSmtpPort(smtpPort);
        connection.setSmtpUsername(smtpUsername);
        connection.setSmtpPassword(encryptOrPassThrough(smtpPassword));
        connection.setSmtpSslEnabled(smtpSslEnabled);
        connection.setSmtpStartTlsEnabled(smtpStartTlsEnabled);
        connection.setUpdatedAt(LocalDateTime.now());
        if (connection.getChannelActive() == null) {
            connection.setChannelActive(false);
        }

        mailboxConnectionRepository.save(connection);
    }

    private void verifySmtpCredentials(
            String host,
            int port,
            String username,
            String password,
            boolean sslEnabled,
            boolean startTlsEnabled
    ) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(host);
        sender.setPort(port);
        sender.setUsername(username);
        sender.setPassword(password);

        Properties props = sender.getJavaMailProperties();
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.ssl.enable", String.valueOf(sslEnabled));
        props.put("mail.smtp.starttls.enable", String.valueOf(startTlsEnabled));
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");

        try {
            sender.testConnection();
        } catch (MessagingException ex) {
            throw new IllegalArgumentException("Cannot connect to SMTP server: " + ex.getMessage(), ex);
        }
    }

    private void verifyImapCredentials(
            String host,
            int port,
            String username,
            String password,
            String folderName,
            boolean sslEnabled
    ) {
        Store store = null;
        Folder folder = null;

        try {
            String protocol = sslEnabled ? "imaps" : "imap";
            Session session = Session.getInstance(buildImapProps(protocol, host, port, sslEnabled));
            store = session.getStore(protocol);
            store.connect(host, port, username, password);
            folder = store.getFolder(folderName);
            if (!folder.exists()) {
                throw new IllegalArgumentException("IMAP folder does not exist: " + folderName);
            }
        } catch (AuthenticationFailedException ex) {
            throw new IllegalArgumentException("Invalid IMAP username or password", ex);
        } catch (MessagingException ex) {
            throw new IllegalArgumentException("Cannot connect to IMAP mailbox: " + ex.getMessage(), ex);
        } finally {
            try {
                if (folder != null && folder.isOpen()) {
                    folder.close(false);
                }
            } catch (Exception ignored) {
            }

            try {
                if (store != null && store.isConnected()) {
                    store.close();
                }
            } catch (Exception ignored) {
            }
        }
    }

    private Properties buildImapProps(String protocol, String host, int port, boolean sslEnabled) {
        Properties props = new Properties();
        props.put("mail.store.protocol", protocol);
        props.put("mail." + protocol + ".host", host);
        props.put("mail." + protocol + ".port", String.valueOf(port));
        props.put("mail." + protocol + ".connectiontimeout", "10000");
        props.put("mail." + protocol + ".timeout", "10000");

        if (sslEnabled) {
            props.put("mail.imaps.ssl.enable", "true");
        } else {
            props.put("mail.imap.ssl.enable", "false");
            props.put("mail.imap.starttls.enable", "true");
            props.put("mail.imap.starttls.required", "false");
        }

        return props;
    }

    private String normalizeMailboxPassword(String host, String password) {
        String trimmed = password == null ? "" : password.trim();
        if (host != null && host.toLowerCase().contains("gmail.com")) {
            return trimmed.replaceAll("\\s+", "");
        }
        return trimmed;
    }

    private String firstNonBlank(String first, String fallback) {
        return first != null && !first.isBlank() ? first.trim() : fallback;
    }

    private String encryptOrPassThrough(String value) {
        return value;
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
    private String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }

        return email.trim().toLowerCase();
    }

    private void assertMailboxCanConnect(String mailboxEmail) {
        String normalizedEmail = normalizeEmail(mailboxEmail);

        if (normalizedEmail == null) {
            throw new IllegalArgumentException("Mailbox email is required");
        }

        List<MailboxConnection> existingConnections =
                mailboxConnectionRepository
                        .findByMailboxEmailIgnoreCaseAndStatus(
                                normalizedEmail,
                                "CONNECTED"
                        );

        boolean usedByActiveChannel = existingConnections.stream()
                .anyMatch(connection ->
                        Boolean.TRUE.equals(connection.getChannelActive())
                );

        if (usedByActiveChannel) {
            throw new MailboxAlreadyConnectedException(
                    "This mailbox has been connected to an active email channel."
            );
        }
    }

}
