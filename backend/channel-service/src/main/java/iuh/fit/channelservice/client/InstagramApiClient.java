package iuh.fit.channelservice.client;

import iuh.fit.channelservice.dto.instagram.InstagramAccountProfile;
import iuh.fit.channelservice.dto.instagram.InstagramTokenResponse;
import iuh.fit.channelservice.exception.InstagramApiException;
import iuh.fit.channelservice.util.SecretMasker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
@Slf4j
public class InstagramApiClient {

    private final RestClient restClient;
    private final String graphBaseUrl;
    private final String unifiedGraphBaseUrl;
    private final String graphVersion;
    private final String apiBaseUrl;

    public InstagramApiClient(
            @Value("${instagram.graph.base-url:https://graph.instagram.com}") String graphBaseUrl,
            @Value("${instagram.unified.graph-base-url:https://graph.facebook.com}") String unifiedGraphBaseUrl,
            @Value("${instagram.graph.version:v21.0}") String graphVersion,
            @Value("${instagram.api.base-url:https://api.instagram.com}") String apiBaseUrl,
            @Value("${instagram.graph.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${instagram.graph.read-timeout-ms:10000}") int readTimeoutMs) {
        this.graphBaseUrl = trimTrailingSlash(graphBaseUrl);
        this.unifiedGraphBaseUrl = trimTrailingSlash(unifiedGraphBaseUrl);
        this.graphVersion = trimSlashes(graphVersion);
        this.apiBaseUrl = trimTrailingSlash(apiBaseUrl);

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    public InstagramTokenResponse exchangeCodeForShortLivedToken(String appId, String appSecret, String redirectUri,
            String code) {
        if (code == null || code.isBlank()) {
            throw new InstagramApiException("Missing Instagram authorization code.", 400);
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", appId);
        form.add("client_secret", appSecret);
        form.add("grant_type", "authorization_code");
        form.add("redirect_uri", redirectUri);
        form.add("code", code);

        Map<String, Object> response;
        try {
            response = restClient.post()
                    .uri(apiBaseUrl + "/oauth/access_token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                    })
                    .body(Map.class);
        } catch (RestClientException ex) {
            throw new InstagramApiException(
                    "Could not exchange Instagram OAuth code: " + SecretMasker.mask(ex.getMessage(), appSecret), ex);
        }
        if (response == null) {
            throw new InstagramApiException("Instagram OAuth token endpoint returned an empty response.",
                    (Integer) null);
        }
        checkError(response);
        String accessToken = string(response.get("access_token"));
        if (accessToken == null || accessToken.isBlank()) {
            throw new InstagramApiException("Instagram OAuth did not return an access_token.", 502);
        }
        return InstagramTokenResponse.builder()
                .accessToken(accessToken)
                .userId(string(response.get("user_id")))
                .build();
    }

    public InstagramTokenResponse exchangeForLongLivedToken(String appSecret, String shortLivedToken) {
        String url = UriComponentsBuilder.fromUriString(graphBaseUrl + "/access_token")
                .queryParam("grant_type", "ig_exchange_token")
                .queryParam("client_secret", appSecret)
                .queryParam("access_token", shortLivedToken)
                .build()
                .toUriString();

        Map<String, Object> response = getJson(url, null, shortLivedToken, "exchange long-lived token");
        String accessToken = string(response.get("access_token"));
        if (accessToken == null || accessToken.isBlank()) {
            throw new InstagramApiException("Instagram long-lived token exchange returned no access_token.", 502);
        }
        return InstagramTokenResponse.builder()
                .accessToken(accessToken)
                .tokenType(string(response.get("token_type")))
                .expiresIn(longValue(response.get("expires_in")))
                .build();
    }

    public InstagramTokenResponse refreshLongLivedToken(String accessToken) {
        String url = UriComponentsBuilder.fromUriString(graphBaseUrl + "/refresh_access_token")
                .queryParam("grant_type", "ig_refresh_token")
                .queryParam("access_token", accessToken)
                .build()
                .toUriString();

        Map<String, Object> response = getJson(url, null, accessToken, "refresh long-lived token");
        String refreshed = string(response.get("access_token"));
        if (refreshed == null || refreshed.isBlank()) {
            throw new InstagramApiException("Instagram token refresh returned no access_token.", 502);
        }
        return InstagramTokenResponse.builder()
                .accessToken(refreshed)
                .tokenType(string(response.get("token_type")))
                .expiresIn(longValue(response.get("expires_in")))
                .build();
    }

    public InstagramTokenResponse exchangeCodeForUnifiedSuat(String appId, String appSecret, String redirectUri,
            String code) {
        if (code == null || code.isBlank()) {
            throw new InstagramApiException("Missing Instagram Unified Login authorization code.", 400);
        }
        String url = UriComponentsBuilder
                .fromUriString(unifiedGraphBaseUrl + "/" + graphVersion + "/oauth/access_token")
                .queryParam("client_id", appId)
                .queryParam("client_secret", appSecret)
                .queryParam("redirect_uri", redirectUri)
                .queryParam("code", code)
                .build()
                .toUriString();
        Map<String, Object> response = getJson(url, null, appSecret, "exchange Unified Login code for SUAT");
        String accessToken = string(response.get("access_token"));
        if (accessToken == null || accessToken.isBlank()) {
            throw new InstagramApiException("Meta Unified Login did not return an access_token.", 502);
        }
        return InstagramTokenResponse.builder()
                .accessToken(accessToken)
                .tokenType(string(response.get("token_type")))
                .expiresIn(longValue(response.get("expires_in")))
                .build();
    }

    @SuppressWarnings("unchecked")
    public InstagramAccountProfile discoverUnifiedInstagramAccount(String appId, String appSecret, String accessToken) {
        // 1. Inspect granular_scopes via /debug_token (works for Unified Login even without a Facebook Page)
        try {
            URI debugUri = UriComponentsBuilder
                    .fromUriString(unifiedGraphBaseUrl + "/" + graphVersion + "/debug_token")
                    .queryParam("input_token", accessToken)
                    .queryParam("access_token", appId + "|" + appSecret)
                    .build()
                    .encode()
                    .toUri();
            Map<String, Object> debugRes = getJsonUri(debugUri, null, appSecret, "inspect Unified Login token");
            Object dataObj = debugRes.get("data");
            if (dataObj instanceof Map<?, ?> dataMap
                    && dataMap.get("granular_scopes") instanceof java.util.List<?> scopes) {
                log.info("Unified Login /debug_token granular_scopes={}", scopes);
                for (Object scopeObj : scopes) {
                    if (scopeObj instanceof Map<?, ?> scopeMap) {
                        String scope = string(scopeMap.get("scope"));
                        if (scope != null && scope.contains("instagram")
                                && scopeMap.get("target_ids") instanceof java.util.List<?> targets
                                && !targets.isEmpty()) {
                            String targetId = string(targets.get(0));
                            if (targetId != null && !targetId.isBlank()) {
                                return fetchUnifiedIgAccountById(accessToken, targetId);
                            }
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Unified Login /debug_token lookup did not return an IG account: {}", ex.getMessage());
        }

        // 2. Try /me/assigned_instagram_accounts (official SUAT endpoint for Unified Login IG accounts)
        try {
            URI assignedUri = UriComponentsBuilder
                    .fromUriString(unifiedGraphBaseUrl + "/" + graphVersion + "/me/assigned_instagram_accounts")
                    .queryParam("fields", "id,username,name,profile_picture_url")
                    .build()
                    .encode()
                    .toUri();
            Map<String, Object> res = getJsonUri(assignedUri, accessToken, accessToken, "fetch assigned Instagram accounts");
            InstagramAccountProfile found = firstProfileFromDataList(res.get("data"));
            if (found != null) {
                return found;
            }
        } catch (Exception ex) {
            log.warn("Unified Login /me/assigned_instagram_accounts lookup failed: {}", ex.getMessage());
        }

        // 3. Try /me/instagram_accounts
        try {
            URI igAccountsUri = UriComponentsBuilder
                    .fromUriString(unifiedGraphBaseUrl + "/" + graphVersion + "/me/instagram_accounts")
                    .queryParam("fields", "id,username,name,profile_picture_url")
                    .build()
                    .encode()
                    .toUri();
            Map<String, Object> res = getJsonUri(igAccountsUri, accessToken, accessToken, "fetch me/instagram_accounts");
            InstagramAccountProfile found = firstProfileFromDataList(res.get("data"));
            if (found != null) {
                return found;
            }
        } catch (Exception ex) {
            log.warn("Unified Login /me/instagram_accounts lookup failed: {}", ex.getMessage());
        }

        // 4. Try /me/accounts with linked instagram_business_account (properly URL-encoded)
        try {
            URI accountsUri = UriComponentsBuilder
                    .fromUriString(unifiedGraphBaseUrl + "/" + graphVersion + "/me/accounts")
                    .queryParam("fields", "id,name,instagram_business_account{id,username,name,profile_picture_url}")
                    .build()
                    .encode()
                    .toUri();
            Map<String, Object> accountsRes = getJsonUri(accountsUri, accessToken, accessToken,
                    "fetch Unified Login accounts");
            Object dataObj = accountsRes.get("data");
            if (dataObj instanceof java.util.List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> pageMap) {
                        Object igObj = pageMap.get("instagram_business_account");
                        if (igObj instanceof Map<?, ?> igMap && igMap.get("id") != null) {
                            String igId = string(igMap.get("id"));
                            return InstagramAccountProfile.builder()
                                    .id(igId)
                                    .userId(igId)
                                    .username(string(igMap.get("username")))
                                    .name(string(igMap.get("name")))
                                    .profilePictureUrl(string(igMap.get("profile_picture_url")))
                                    .build();
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Unified Login /me/accounts lookup did not return an IG account: {}", ex.getMessage());
        }

        throw new InstagramApiException(
                "Could not discover the granted Instagram account from Meta Unified Login. Please ensure an Instagram Professional account was selected.",
                502);
    }

    private InstagramAccountProfile fetchUnifiedIgAccountById(String accessToken, String targetId) {
        URI igUri = UriComponentsBuilder
                .fromUriString(unifiedGraphBaseUrl + "/" + graphVersion + "/" + targetId)
                .queryParam("fields", "id,username,name,profile_picture_url")
                .build()
                .encode()
                .toUri();
        Map<String, Object> igMap = getJsonUri(igUri, accessToken, accessToken, "fetch IG business account");
        return InstagramAccountProfile.builder()
                .id(targetId)
                .userId(targetId)
                .username(string(igMap.get("username")))
                .name(string(igMap.get("name")))
                .profilePictureUrl(string(igMap.get("profile_picture_url")))
                .build();
    }

    private InstagramAccountProfile firstProfileFromDataList(Object dataObj) {
        if (dataObj instanceof java.util.List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> igMap && igMap.get("id") != null) {
                    String igId = string(igMap.get("id"));
                    return InstagramAccountProfile.builder()
                            .id(igId)
                            .userId(igId)
                            .username(string(igMap.get("username")))
                            .name(string(igMap.get("name")))
                            .profilePictureUrl(string(igMap.get("profile_picture_url")))
                            .build();
                }
            }
        }
        return null;
    }

    public InstagramAccountProfile getMyAccount(String accessToken) {
        String url = UriComponentsBuilder.fromUriString(graphBaseUrl + "/" + graphVersion + "/me")
                .queryParam("fields", "id,user_id,username,name,profile_picture_url")
                .build()
                .toUriString();
        Map<String, Object> response = getJson(url, accessToken, accessToken, "fetch Instagram account profile");
        return InstagramAccountProfile.builder()
                .id(string(response.get("id")))
                .userId(string(response.get("user_id")))
                .username(string(response.get("username")))
                .name(string(response.get("name")))
                .profilePictureUrl(string(response.get("profile_picture_url")))
                .build();
    }

    public InstagramAccountProfile getUserProfile(String accessToken, String igsid) {
        return getUserProfile(accessToken, igsid, false);
    }

    public InstagramAccountProfile getUserProfile(String accessToken, String igsid, boolean unified) {
        String base = unified ? unifiedGraphBaseUrl : graphBaseUrl;
        String url = UriComponentsBuilder.fromUriString(base + "/" + graphVersion + "/" + igsid)
                .queryParam("fields", "name,username,profile_pic")
                .build()
                .toUriString();
        Map<String, Object> response = getJson(url, accessToken, accessToken, "fetch Instagram sender profile");
        return InstagramAccountProfile.builder()
                .id(igsid)
                .username(string(response.get("username")))
                .name(string(response.get("name")))
                .profilePic(string(response.get("profile_pic")))
                .build();
    }

    public void subscribeAppToMessages(String accessToken, String igUserId) {
        subscribeAppToMessages(accessToken, igUserId, false);
    }

    public void subscribeAppToMessages(String accessToken, String igUserId, boolean unified) {
        try {
            subscribeAppToFields(accessToken, igUserId, unified, "messages,message_reactions");
        } catch (InstagramApiException ex) {
            log.warn("Could not subscribe Instagram account igUserId={} to messages,message_reactions ({}); falling back to messages only",
                    igUserId, ex.getMessage());
            subscribeAppToFields(accessToken, igUserId, unified, "messages");
        }
    }

    private void subscribeAppToFields(String accessToken, String igUserId, boolean unified, String fields) {
        String base = unified ? unifiedGraphBaseUrl : graphBaseUrl;
        String url = UriComponentsBuilder
                .fromUriString(base + "/" + graphVersion + "/" + igUserId + "/subscribed_apps")
                .queryParam("subscribed_fields", fields)
                .build()
                .toUriString();
        Map<String, Object> response;
        try {
            response = restClient.post()
                    .uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                    })
                    .body(Map.class);
        } catch (RestClientException ex) {
            throw new InstagramApiException(
                    "Could not subscribe Instagram account to messages webhook: "
                            + SecretMasker.mask(ex.getMessage(), accessToken),
                    ex);
        }
        if (response != null) {
            checkError(response);
        }
        log.info("Subscribed Instagram account igUserId={} unified={} fields={} response={}",
                igUserId, unified, fields, response);
    }

    public void logAccountDiagnostics(String accessToken, String igUserId, boolean unified) {
        String base = unified ? unifiedGraphBaseUrl : graphBaseUrl;
        try {
            URI subUri = UriComponentsBuilder
                    .fromUriString(base + "/" + graphVersion + "/" + igUserId + "/subscribed_apps")
                    .build().encode().toUri();
            Map<String, Object> subRes = getJsonUri(subUri, accessToken, accessToken, "get subscribed_apps");
            log.info("Instagram diagnostic subscribed_apps igUserId={} unified={} response={}", igUserId, unified, subRes);
        } catch (Exception ex) {
            log.warn("Instagram diagnostic subscribed_apps failed igUserId={} unified={}: {}", igUserId, unified, ex.getMessage());
        }
        try {
            URI convUri = UriComponentsBuilder
                    .fromUriString(base + "/" + graphVersion + "/" + igUserId + "/conversations")
                    .queryParam("platform", "instagram")
                    .build().encode().toUri();
            Map<String, Object> convRes = getJsonUri(convUri, accessToken, accessToken, "get conversations");
            log.info("Instagram diagnostic conversations igUserId={} unified={} response={}", igUserId, unified, convRes);
        } catch (Exception ex) {
            log.warn("Instagram diagnostic conversations failed igUserId={} unified={}: {}", igUserId, unified, ex.getMessage());
        }
    }

    public String sendTextMessage(String accessToken, String igUserId, String recipientIgsid, String text) {
        return sendTextMessage(accessToken, igUserId, recipientIgsid, text, false);
    }

    public String sendTextMessage(String accessToken, String igUserId, String recipientIgsid, String text,
            boolean unified) {
        if (accessToken == null || accessToken.isBlank()) {
            throw new InstagramApiException("Missing Instagram Access Token.", 401);
        }
        if (igUserId == null || igUserId.isBlank()) {
            throw new InstagramApiException("Missing Instagram Account User ID.", 400);
        }
        if (recipientIgsid == null || recipientIgsid.isBlank()) {
            throw new InstagramApiException("Missing Instagram recipient IGSID.", 400);
        }
        if (text == null || text.isBlank()) {
            throw new InstagramApiException("Missing Instagram message text.", 400);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("recipient", Map.of("id", recipientIgsid));
        body.put("message", Map.of("text", text));

        Map<String, Object> response = postMessage(accessToken, igUserId, body, unified);
        log.info("Sent Instagram DM text igUserId={} recipientIgsid={} messageId={}",
                igUserId, recipientIgsid, response.get("message_id"));
        return string(response.get("message_id"));
    }

    public void sendMessageReaction(String accessToken, String igUserId, String recipientIgsid,
            String messageMid, String emoji, boolean unified) {
        sendOrRemoveReaction(accessToken, igUserId, recipientIgsid, messageMid, emoji, false, unified);
    }

    public void removeMessageReaction(String accessToken, String igUserId, String recipientIgsid,
            String messageMid, boolean unified) {
        sendOrRemoveReaction(accessToken, igUserId, recipientIgsid, messageMid, null, true, unified);
    }

    private void sendOrRemoveReaction(String accessToken, String igUserId, String recipientIgsid,
            String messageMid, String emoji, boolean remove, boolean unified) {
        if (accessToken == null || accessToken.isBlank()) {
            throw new InstagramApiException("Missing Instagram Access Token.", 401);
        }
        if (igUserId == null || igUserId.isBlank()) {
            throw new InstagramApiException("Missing Instagram Account User ID.", 400);
        }
        if (recipientIgsid == null || recipientIgsid.isBlank()) {
            throw new InstagramApiException("Missing Instagram recipient IGSID.", 400);
        }
        if (messageMid == null || messageMid.isBlank()) {
            throw new InstagramApiException("Missing Instagram target message MID.", 400);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("message_id", messageMid);
        if (!remove) {
            if (emoji == null || emoji.isBlank()) {
                throw new InstagramApiException("Missing Instagram reaction emoji.", 400);
            }
            payload.put("reaction", emoji);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("recipient", Map.of("id", recipientIgsid));
        body.put("sender_action", remove ? "unreact" : "react");
        body.put("payload", payload);

        postMessage(accessToken, igUserId, body, unified);
        log.info("Sent Instagram DM reaction igUserId={} recipientIgsid={} mid={} action={} emoji={}",
                igUserId, recipientIgsid, messageMid, remove ? "unreact" : "react", emoji);
    }

    public String sendAttachmentMessage(String accessToken, String igUserId, String recipientIgsid,
            String attachmentType, String fileUrl) {
        return sendAttachmentMessage(accessToken, igUserId, recipientIgsid, attachmentType, fileUrl, false);
    }

    public String sendAttachmentMessage(String accessToken, String igUserId, String recipientIgsid,
            String attachmentType, String fileUrl, boolean unified) {
        if (accessToken == null || accessToken.isBlank()) {
            throw new InstagramApiException("Missing Instagram Access Token.", 401);
        }
        if (igUserId == null || igUserId.isBlank()) {
            throw new InstagramApiException("Missing Instagram Account User ID.", 400);
        }
        if (recipientIgsid == null || recipientIgsid.isBlank()) {
            throw new InstagramApiException("Missing Instagram recipient IGSID.", 400);
        }
        if (fileUrl == null || fileUrl.isBlank()) {
            throw new InstagramApiException("Missing Instagram attachment URL.", 400);
        }

        Map<String, Object> attachment = new LinkedHashMap<>();
        attachment.put("type", attachmentType);
        attachment.put("payload", Map.of("url", fileUrl));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("recipient", Map.of("id", recipientIgsid));
        body.put("message", Map.of("attachment", attachment));

        Map<String, Object> response = postMessage(accessToken, igUserId, body, unified);
        log.info("Sent Instagram DM attachment igUserId={} recipientIgsid={} type={} messageId={}",
                igUserId, recipientIgsid, attachmentType, response.get("message_id"));
        return string(response.get("message_id"));
    }

    private Map<String, Object> postMessage(String accessToken, String igUserId, Map<String, Object> body,
            boolean unified) {
        String base = unified ? unifiedGraphBaseUrl : graphBaseUrl;
        String url = base + "/" + graphVersion + "/" + igUserId + "/messages";
        Map<String, Object> response;
        try {
            response = restClient.post()
                    .uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                    })
                    .body(Map.class);
        } catch (RestClientException ex) {
            throw new InstagramApiException(
                    "Could not call Instagram Send API: " + SecretMasker.mask(ex.getMessage(), accessToken), ex);
        }
        if (response == null) {
            throw new InstagramApiException("Instagram Send API returned an empty response.", (Integer) null);
        }
        checkError(response);
        return response;
    }

    private Map<String, Object> getJson(String url, String bearerToken, String secretToMask, String action) {
        return getJsonUri(java.net.URI.create(url), bearerToken, secretToMask, action);
    }

    private Map<String, Object> getJsonUri(java.net.URI uri, String bearerToken, String secretToMask, String action) {
        Map<String, Object> response;
        try {
            RestClient.RequestHeadersSpec<?> req = restClient.get().uri(uri);
            if (bearerToken != null && !bearerToken.isBlank()) {
                req = req.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
            }
            response = req.retrieve()
                    .onStatus(HttpStatusCode::isError, (r, res) -> {
                    })
                    .body(Map.class);
        } catch (RestClientException ex) {
            throw new InstagramApiException(
                    "Could not " + action + ": " + SecretMasker.mask(ex.getMessage(), secretToMask), ex);
        }
        if (response == null) {
            throw new InstagramApiException("Instagram API returned an empty response while trying to " + action + ".",
                    (Integer) null);
        }
        checkError(response);
        return response;
    }

    private void checkError(Map<String, Object> response) {
        Object error = response.get("error");
        if (error instanceof Map<?, ?> errorMap) {
            log.warn("Instagram Graph API error response={}", errorMap);
            String message = string(errorMap.get("message"));
            String userMsg = string(errorMap.get("error_user_msg"));
            Integer code = intValue(errorMap.get("code"));
            Integer subcode = intValue(errorMap.get("error_subcode"));
            String fullMessage = message != null ? message : "Instagram API returned an error.";
            if (userMsg != null && !userMsg.isBlank()) {
                fullMessage = fullMessage + " (" + userMsg + ")";
            }
            throw new InstagramApiException(fullMessage, null, code, subcode);
        }
        if (response.containsKey("error_message")) {
            throw new InstagramApiException(
                    string(response.get("error_message")),
                    intValue(response.get("code")),
                    intValue(response.get("code")),
                    null);
        }
    }

    private static String string(Object value) {
        return value != null ? String.valueOf(value) : null;
    }

    private static Integer intValue(Object value) {
        if (value instanceof Number n)
            return n.intValue();
        try {
            return value != null ? Integer.parseInt(String.valueOf(value)) : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Long longValue(Object value) {
        if (value instanceof Number n)
            return n.longValue();
        try {
            return value != null ? Long.parseLong(String.valueOf(value)) : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String trimTrailingSlash(String value) {
        if (value == null)
            return "";
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private static String trimSlashes(String value) {
        if (value == null)
            return "";
        return value.replaceAll("^/+|/+$", "");
    }
}
