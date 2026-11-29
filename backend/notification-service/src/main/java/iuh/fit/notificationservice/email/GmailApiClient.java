package iuh.fit.notificationservice.email;

import iuh.fit.notificationservice.dto.response.GoogleTokenResponse;
import iuh.fit.notificationservice.email.dto.GmailAttachmentResponse;
import iuh.fit.notificationservice.email.dto.GmailHistoryResponse;
import iuh.fit.notificationservice.email.dto.GmailMessageResponse;
import iuh.fit.notificationservice.email.dto.GmailProfileResponse;
import iuh.fit.notificationservice.exception.GmailApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

@Component
@RequiredArgsConstructor
public class GmailApiClient {

    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String BASE_URL = "https://gmail.googleapis.com/gmail/v1/users/me";

    private final RestTemplate restTemplate = new RestTemplate();

    public GoogleTokenResponse refreshAccessToken(String clientId, String clientSecret, String refreshToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("refresh_token", refreshToken);
        form.add("grant_type", "refresh_token");

        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(form, headers);
        ResponseEntity<GoogleTokenResponse> response = restTemplate.exchange(
                TOKEN_URL,
                HttpMethod.POST,
                request,
                GoogleTokenResponse.class
        );

        GoogleTokenResponse body = response.getBody();
        if (body == null || body.getAccessToken() == null || body.getAccessToken().isBlank()) {
            throw new IllegalArgumentException("Google refresh token exchange returned empty access token");
        }

        return body;
    }

    public GmailProfileResponse getProfile(String accessToken) {
        return exchangeForObject(
                UriComponentsBuilder.fromHttpUrl(BASE_URL + "/profile").build().encode().toUriString(),
                accessToken,
                GmailProfileResponse.class
        );
    }

    public GmailHistoryResponse getHistory(String accessToken, String startHistoryId) {
        String url = UriComponentsBuilder.fromHttpUrl(BASE_URL + "/history")
                .queryParam("startHistoryId", startHistoryId)
                .queryParam("historyTypes", "messageAdded")
                .queryParam("labelId", "INBOX")
                .build()
                .encode()
                .toUriString();

        return exchangeForObject(url, accessToken, GmailHistoryResponse.class);
    }

    public GmailMessageResponse getMessage(String accessToken, String messageId) {
        String url = UriComponentsBuilder.fromHttpUrl(BASE_URL + "/messages/" + messageId)
                .queryParam("format", "full")
                .build()
                .encode()
                .toUriString();

        return exchangeForObject(url, accessToken, GmailMessageResponse.class);
    }

    private <T> T exchangeForObject(String url, String accessToken, Class<T> responseType) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(accessToken);
            HttpEntity<Void> request = new HttpEntity<>(headers);

            ResponseEntity<T> response = restTemplate.exchange(
                    url,
                    HttpMethod.GET,
                    request,
                    responseType
            );

            T body = response.getBody();
            if (body == null) {
                throw new IllegalArgumentException("Google API returned null body for " + url);
            }
            return body;
        } catch (RestClientResponseException ex) {
            throw new GmailApiException(
                    "Google API request failed: " + url,
                    ex.getStatusCode().value(),
                    ex
            );
        }
    }
    public GmailAttachmentResponse getAttachment(String accessToken, String messageId, String attachmentId) {
        String url= UriComponentsBuilder.fromHttpUrl(
                BASE_URL
                +"/messages/"
                +messageId
                +"/attachments/"
                +attachmentId)
                .build()
                .encode()
                .toUriString();
        return exchangeForObject(url, accessToken, GmailAttachmentResponse.class);


    }
}
