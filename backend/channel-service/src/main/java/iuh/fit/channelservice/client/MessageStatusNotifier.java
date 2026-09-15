package iuh.fit.channelservice.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;

@Component
@Slf4j
public class MessageStatusNotifier {

    private final RestClient restClient;

    public MessageStatusNotifier(@Value("${message.service.base-url}") String messageServiceBaseUrl) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(2))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder()
                .baseUrl(messageServiceBaseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    public void delivered(String messageId) {
        update(messageId, "DELIVERED");
    }

    public void failed(String messageId) {
        update(messageId, "FAILED");
    }

    private void update(String messageId, String status) {
        try {
            restClient.patch()
                    .uri("/api/v1/messages/{messageId}/status", messageId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("status", status))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Không cập nhật được trạng thái {} cho tin nhắn {}: {}", status, messageId, ex.getMessage());
        }
    }
}
