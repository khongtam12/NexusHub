package iuh.fit.channelservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

@FeignClient(name = "storage-service", url = "${storage.service.base-url:http://localhost:8088}")
public interface StorageClient {

    @GetMapping("/api/v1/storage/presigned-url")
    Map<String, Object> getPresignedUrl(@RequestParam("key") String key, @RequestParam("contentType") String contentType);

    @PostMapping("/api/v1/storage/internal/chat-attachments/read-url")
    PrivateChatRead createPrivateChatRead(@RequestHeader("X-Internal-Service-Token") String token,
            @RequestBody PrivateChatReadRequest request);

    record PrivateChatReadRequest(String tenantId, String key) {}

    record PrivateChatRead(String url, java.time.Instant expiresAt) {}
}
