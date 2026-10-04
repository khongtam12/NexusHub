package iuh.fit.channelservice.client;

import iuh.fit.channelservice.exception.FacebookApiException;
import iuh.fit.channelservice.dto.facebook.FacebookPageAccount;
import iuh.fit.channelservice.dto.facebook.FacebookUserProfile;
import iuh.fit.channelservice.util.SecretMasker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@Slf4j
public class FacebookApiClient {

    private final RestClient restClient;
    private final String graphBaseUrl;
    private final String graphVersion;

    public FacebookApiClient(
            @Value("${facebook.graph.base-url:https://graph.facebook.com}") String graphBaseUrl,
            @Value("${facebook.graph.version:v24.0}") String graphVersion,
            @Value("${facebook.graph.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${facebook.graph.read-timeout-ms:10000}") int readTimeoutMs) {
        this.graphBaseUrl = trimTrailingSlash(graphBaseUrl);
        this.graphVersion = trimSlashes(graphVersion);

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    public void sendTextMessage(String pageAccessToken, String recipientPsid, String text) {
        if (pageAccessToken == null || pageAccessToken.isBlank()) {
            throw new FacebookApiException("Missing Facebook Page Access Token.", 401);
        }
        if (recipientPsid == null || recipientPsid.isBlank()) {
            throw new FacebookApiException("Missing Facebook recipient PSID.", 400);
        }
        if (text == null || text.isBlank()) {
            throw new FacebookApiException("Missing Facebook message text.", 400);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("recipient", Map.of("id", recipientPsid));
        body.put("messaging_type", "RESPONSE");
        body.put("message", Map.of("text", text));

        Map<String, Object> response;
        try {
            response = restClient.post()
                    .uri(messagesUrl())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + pageAccessToken)
                    .body(body)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (request, res) -> {
                    })
                    .body(Map.class);
        } catch (RestClientException ex) {
            throw new FacebookApiException(
                    "Could not call Facebook Send API: " + SecretMasker.mask(ex.getMessage(), pageAccessToken),
                    ex);
        }

        if (response == null) {
            throw new FacebookApiException("Facebook Send API returned an empty response.", (Integer) null);
        }
        Object error = response.get("error");
        if (error instanceof Map<?, ?> errorMap) {
            throw toApiException(errorMap);
        }
        log.info("Sent Facebook Messenger text recipientPsid={} messageId={}",
                recipientPsid, response.get("message_id"));
    }

    public void subscribePage(String pageAccessToken, String subscribedFields) {
        if (pageAccessToken == null || pageAccessToken.isBlank()) {
            throw new FacebookApiException("Missing Facebook Page Access Token.", 401);
        }
        if (subscribedFields == null || subscribedFields.isBlank()) {
            throw new FacebookApiException("Missing Facebook subscribed fields.", 400);
        }

        Map<String, Object> response;
        try {
            response = restClient.post()
                    .uri(subscribedAppsUrl())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + pageAccessToken)
                    .body(Map.of("subscribed_fields", subscribedFields))
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (request, res) -> {
                    })
                    .body(Map.class);
        } catch (RestClientException ex) {
            throw new FacebookApiException(
                    "Could not call Facebook subscribed_apps API: "
                            + SecretMasker.mask(ex.getMessage(), pageAccessToken),
                    ex);
        }

        if (response == null) {
            throw new FacebookApiException("Facebook subscribed_apps API returned an empty response.", (Integer) null);
        }
        Object error = response.get("error");
        if (error instanceof Map<?, ?> errorMap) {
            throw toApiException("Facebook subscribed_apps API rejected request", errorMap);
        }
        Object success = response.get("success");
        if (success instanceof Boolean ok && !ok) {
            throw new FacebookApiException("Facebook subscribed_apps API returned success=false.", (Integer) null);
        }
        log.info("Subscribed Facebook Page to app fields={}", subscribedFields);
    }

    public String exchangeCodeForUserAccessToken(String appId, String appSecret, String redirectUri, String code) {
        if (appId == null || appId.isBlank()) {
            throw new FacebookApiException("Missing Facebook App ID.", 400);
        }
        if (appSecret == null || appSecret.isBlank()) {
            throw new FacebookApiException("Missing Facebook App Secret.", 400);
        }
        if (redirectUri == null || redirectUri.isBlank()) {
            throw new FacebookApiException("Missing Facebook OAuth redirect URI.", 400);
        }
        if (code == null || code.isBlank()) {
            throw new FacebookApiException("Missing Facebook OAuth code.", 400);
        }

        Map<String, Object> response;
        try {
            response = restClient.get()
                    .uri(oauthAccessTokenUrl(appId, appSecret, redirectUri, code))
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (request, res) -> {
                    })
                    .body(Map.class);
        } catch (RestClientException ex) {
            throw new FacebookApiException(
                    "Could not exchange Facebook OAuth code: " + SecretMasker.mask(ex.getMessage(), appSecret),
                    ex);
        }
        if (response == null) {
            throw new FacebookApiException("Facebook OAuth token API returned an empty response.", (Integer) null);
        }
        Object error = response.get("error");
        if (error instanceof Map<?, ?> errorMap) {
            throw toApiException("Facebook OAuth token API rejected request", errorMap);
        }
        Object accessToken = response.get("access_token");
        if (accessToken == null || String.valueOf(accessToken).isBlank()) {
            throw new FacebookApiException("Facebook OAuth token API did not return access_token.", (Integer) null);
        }
        return String.valueOf(accessToken);
    }

    public List<FacebookPageAccount> getManagedPages(String userAccessToken) {
        if (userAccessToken == null || userAccessToken.isBlank()) {
            throw new FacebookApiException("Missing Facebook User Access Token.", 401);
        }

        Map<String, Object> response;
        try {
            response = restClient.get()
                    .uri(managedPagesUrl())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + userAccessToken)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (request, res) -> {
                    })
                    .body(Map.class);
        } catch (RestClientException ex) {
            throw new FacebookApiException(
                    "Could not fetch Facebook Pages: " + SecretMasker.mask(ex.getMessage(), userAccessToken),
                    ex);
        }
        if (response == null) {
            throw new FacebookApiException("Facebook Pages API returned an empty response.", (Integer) null);
        }
        Object error = response.get("error");
        if (error instanceof Map<?, ?> errorMap) {
            throw toApiException("Facebook Pages API rejected request", errorMap);
        }
        Object data = response.get("data");
        if (!(data instanceof List<?> items)) {
            return List.of();
        }
        List<FacebookPageAccount> pages = new ArrayList<>();
        for (Object item : items) {
            if (item instanceof Map<?, ?> page) {
                String id = string(page.get("id"));
                String name = string(page.get("name"));
                String token = string(firstNonNull(page.get("access_token"), page.get("accessToken")));
                if (id != null && token != null) {
                    pages.add(FacebookPageAccount.builder()
                            .id(id)
                            .name(name)
                            .accessToken(token)
                            .build());
                }
            }
        }
        return pages;
    }

    public FacebookUserProfile getUserProfile(String pageAccessToken, String psid) {
        if (pageAccessToken == null || pageAccessToken.isBlank()) {
            throw new FacebookApiException("Missing Facebook Page Access Token.", 401);
        }
        if (psid == null || psid.isBlank()) {
            throw new FacebookApiException("Missing Facebook PSID.", 400);
        }

        Map<String, Object> response;
        try {
            response = restClient.get()
                    .uri(userProfileUrl(psid))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + pageAccessToken)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (request, res) -> {
                    })
                    .body(Map.class);
        } catch (RestClientException ex) {
            throw new FacebookApiException(
                    "Could not fetch Facebook user profile: " + SecretMasker.mask(ex.getMessage(), pageAccessToken),
                    ex);
        }
        if (response == null) {
            throw new FacebookApiException("Facebook user profile API returned an empty response.", (Integer) null);
        }
        Object error = response.get("error");
        if (error instanceof Map<?, ?> errorMap) {
            throw toApiException("Facebook user profile API rejected request", errorMap);
        }
        return FacebookUserProfile.builder()
                .id(string(response.get("id")))
                .firstName(string(firstNonNull(response.get("first_name"), response.get("firstName"))))
                .lastName(string(firstNonNull(response.get("last_name"), response.get("lastName"))))
                .name(string(response.get("name")))
                .profilePic(string(firstNonNull(response.get("profile_pic"), response.get("profilePic"))))
                .build();
    }

    private FacebookApiException toApiException(Map<?, ?> error) {
        return toApiException("Facebook Send API rejected request", error);
    }

    private FacebookApiException toApiException(String prefix, Map<?, ?> error) {
        Integer code = number(error.get("code"));
        Integer retryAfter = number(error.get("error_subcode"));
        Object message = error.get("message");
        String reason = message != null ? String.valueOf(message) : "Unknown Facebook API error";
        return new FacebookApiException(prefix + ": " + reason, code, retryAfter);
    }

    private String messagesUrl() {
        return graphBaseUrl + "/" + graphVersion + "/me/messages";
    }

    private String subscribedAppsUrl() {
        return graphBaseUrl + "/" + graphVersion + "/me/subscribed_apps";
    }

    private String oauthAccessTokenUrl(String appId, String appSecret, String redirectUri, String code) {
        return org.springframework.web.util.UriComponentsBuilder
                .fromUriString(graphBaseUrl + "/" + graphVersion + "/oauth/access_token")
                .queryParam("client_id", appId)
                .queryParam("client_secret", appSecret)
                .queryParam("redirect_uri", redirectUri)
                .queryParam("code", code)
                .build()
                .toUriString();
    }

    private String managedPagesUrl() {
        return graphBaseUrl + "/" + graphVersion + "/me/accounts?fields=id,name,access_token";
    }

    private String userProfileUrl(String psid) {
        return org.springframework.web.util.UriComponentsBuilder
                .fromUriString(graphBaseUrl + "/" + graphVersion + "/" + psid)
                .queryParam("fields", "id,first_name,last_name,name,profile_pic")
                .build()
                .toUriString();
    }

    private static Integer number(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String string(Object value) {
        if (value == null || String.valueOf(value).isBlank()) {
            return null;
        }
        return String.valueOf(value);
    }

    private static Object firstNonNull(Object first, Object second) {
        return first != null ? first : second;
    }

    private static String trimTrailingSlash(String value) {
        if (value == null || value.isBlank()) {
            return "https://graph.facebook.com";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private static String trimSlashes(String value) {
        if (value == null || value.isBlank()) {
            return "v24.0";
        }
        String result = value;
        while (result.startsWith("/")) {
            result = result.substring(1);
        }
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
