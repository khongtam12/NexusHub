package iuh.fit.notificationservice.provider;

import iuh.fit.notificationservice.config.MailOAuthProperties;
import iuh.fit.notificationservice.dto.response.GoogleTokenResponse;
import iuh.fit.notificationservice.dto.response.GoogleUserInfoResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.LocalDateTime;

@Component("GMAIL")
@RequiredArgsConstructor
@Log4j2
public class GmailOAuthProvider implements  MailOAuthProvider{

    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String USERINFO_URL = "https://www.googleapis.com/oauth2/v2/userinfo";

    private final MailOAuthProperties properties;
    private final RestTemplate restTemplate = new RestTemplate();

    @Override
    public String providerName() {
        return "GMAIL";
    }

    @Override
    public String buildAuthorizationUrl(String tenantId, String redirectUri, String state) {
        return UriComponentsBuilder
                .fromHttpUrl("https://accounts.google.com/o/oauth2/v2/auth")
                .queryParam("client_id", properties.getGmail().getClientId())
                .queryParam("redirect_uri", redirectUri)
                .queryParam("response_type", "code")
                .queryParam("scope", String.join(" ",
                        "https://www.googleapis.com/auth/gmail.readonly",
                        "https://www.googleapis.com/auth/gmail.send",
                        "https://www.googleapis.com/auth/userinfo.email"))
                .queryParam("access_type", "offline")
                .queryParam("prompt", "consent")
                .queryParam("state", state)
                .build()
                .encode()
                .toUriString();

    }

    @Override
    public MailOAuthResult exchangeCode(String code, String redirectUri) {
                try {
                    GoogleTokenResponse tokenResponse =exchangeToken(code,redirectUri);
                    GoogleUserInfoResponse userInfo=fetchUserInfo(tokenResponse.getAccessToken());
                    String mailboxEmail=firstNonBlank(userInfo.getEmail(),"");
                    String displayName = firstNonBlank(userInfo.getName(), mailboxEmail);
                    Long expiresIn = tokenResponse.getExpiresIn() != null ? tokenResponse.getExpiresIn() : 3600L;

                    return MailOAuthResult.builder()
                            .tenantId(null)
                            .mailboxEmail(mailboxEmail)
                            .displayName(displayName)
                            .oauthProviderAccountId(firstNonBlank(userInfo.getId(), mailboxEmail))
                            .encryptedAccessToken(encryptOrPassThrough(tokenResponse.getAccessToken()))
                            .encryptedRefreshToken(
                                    tokenResponse.getRefreshToken() != null
                                            ? encryptOrPassThrough(tokenResponse.getRefreshToken())
                                            : null
                            )
                            .tokenExpiresAt(LocalDateTime.now().plusSeconds(expiresIn))
                            .scopes(tokenResponse.getScope())
                            .lastSyncCursor(null)
                            .build();
                } catch (RestClientException ex) {
                    log.error("[GMAIL] Failed to exchange authorization code: {}", ex.getMessage(), ex);
                    throw new IllegalArgumentException("Failed to exchange Gmail authorization code", ex);
                }
    }

    private GoogleTokenResponse exchangeToken(String code, String redirectUri) {
        HttpHeaders headers=new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        MultiValueMap<String,String> form=new LinkedMultiValueMap<>();
        form.add("client_id",properties.getGmail().getClientId());
        form.add("client_secret",properties.getGmail().getClientSecret());
        form.add("redirect_uri",redirectUri);
        form.add("code",code);
        form.add("grant_type","authorization_code");
        HttpEntity<MultiValueMap<String,String>> request=new HttpEntity<>(form,headers);
        ResponseEntity<GoogleTokenResponse> response=restTemplate.exchange(
                TOKEN_URL,
                HttpMethod.POST,
                request,
                GoogleTokenResponse.class
        );
        GoogleTokenResponse body=response.getBody();
        System.out.println("[GMAIL] Got token: " + response.getBody());
        if (body==null || body.getAccessToken()==null || body.getAccessToken().isBlank()) {
            throw new IllegalArgumentException("Google token exchange returned empty access token");
        }
        return body;

    }
    private String encryptOrPassThrough(String value) {
        // Nếu bạn đã có CryptoService, thay logic ở đây bằng mã hóa thật.
        return value;
    }
    private String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a;
        return b;
    }
    private  GoogleUserInfoResponse fetchUserInfo(String accessToken) {
        HttpHeaders headers=new HttpHeaders();
        headers.setBearerAuth(accessToken);
        HttpEntity<Void> request=new HttpEntity<>(headers);
        ResponseEntity<GoogleUserInfoResponse> response=restTemplate.exchange(
                USERINFO_URL,
                HttpMethod.GET,
                request,
                GoogleUserInfoResponse.class
        );
        GoogleUserInfoResponse body=response.getBody();
        if (body==null){
            throw  new IllegalArgumentException("Google user info returned null");
        }
        return body;
    }

}
