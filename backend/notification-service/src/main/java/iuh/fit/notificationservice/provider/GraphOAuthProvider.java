package iuh.fit.notificationservice.provider;

import iuh.fit.notificationservice.config.MailOAuthProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

@Component("MICROSOFT_GRAPH")
@RequiredArgsConstructor
public class GraphOAuthProvider implements MailOAuthProvider {

    private final MailOAuthProperties properties;

    @Override
    public String providerName() {
        return "MICROSOFT_GRAPH";
    }

    @Override
    public String buildAuthorizationUrl(String tenantId, String redirectUri, String state) {
        return UriComponentsBuilder
                .fromHttpUrl("https://login.microsoftonline.com/" + properties.getGraph().getTenant() + "/oauth2/v2.0/authorize")
                .queryParam("client_id", properties.getGraph().getClientId())
                .queryParam("response_type", "code")
                .queryParam("redirect_uri", redirectUri)
                .queryParam("response_mode", "query")
                .queryParam("scope", String.join(" ", "offline_access", "User.Read", "Mail.Read", "Mail.Send"))
                .queryParam("state", state)
                .build(true)
                .toUriString();
    }

    @Override
    public MailOAuthResult exchangeCode(String code, String redirectUri) {
        throw new UnsupportedOperationException("Implement Graph OAuth token exchange");
    }
}
