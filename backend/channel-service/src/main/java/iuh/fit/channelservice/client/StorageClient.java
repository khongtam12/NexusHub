package iuh.fit.channelservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

@FeignClient(name = "storage-service", url = "${storage.service.base-url:http://localhost:8088}")
public interface StorageClient {

    @GetMapping("/api/v1/storage/presigned-url")
    Map<String, Object> getPresignedUrl(@RequestParam("key") String key, @RequestParam("contentType") String contentType);

    @PostMapping("/api/v1/storage/internal/chat-attachments/read-url")
    PrivateChatRead createPrivateChatRead(@RequestHeader("X-Internal-Service-Token") String token,
            @RequestBody PrivateChatReadRequest request);

    @PostMapping("/api/v1/storage/internal/chat-attachments/upload-url")
    PrivateChatUpload createPrivateChatUpload(@RequestHeader("X-Internal-Service-Token") String token,
            @RequestBody PrivateChatUploadRequest request);

    /** Bytes of a stored chat attachment, for channels that upload files instead of passing a URL. */
    @GetMapping("/api/v1/storage/internal/chat-attachments/object")
    ResponseEntity<byte[]> getPrivateChatObject(@RequestHeader("X-Internal-Service-Token") String token,
            @RequestParam("tenantId") String tenantId, @RequestParam("key") String key,
            @RequestParam("legacy") boolean legacy);

    /**
     * Only {@code tenantId} and {@code key} are required. {@code ttlSeconds} is 60–600; {@code legacy}
     * lets a pre-v2 key through, which storage-service accepts only when it carries the same tenant.
     */
    record PrivateChatReadRequest(String tenantId, String key, String contentType, String fileName,
            String disposition, Integer ttlSeconds, Boolean legacy) {
        public PrivateChatReadRequest(String tenantId, String key) {
            this(tenantId, key, null, null, null, null, null);
        }
    }

    record PrivateChatRead(String url, java.time.Instant expiresAt) {}

    record PrivateChatUploadRequest(String tenantId, String fileName, String contentType, Long size) {}

    record PrivateChatUpload(String key, String uploadUrl, java.time.Instant expiresAt,
            Map<String, List<String>> requiredHeaders) {}
}
