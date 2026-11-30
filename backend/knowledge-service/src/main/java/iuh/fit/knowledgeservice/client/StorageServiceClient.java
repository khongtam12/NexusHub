package iuh.fit.knowledgeservice.client;

import iuh.fit.knowledgeservice.dto.response.PresignedUrlResponse;
import iuh.fit.knowledgeservice.dto.response.KnowledgePdfReadResponse;
import iuh.fit.knowledgeservice.dto.response.StorageObjectMetadataResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "storage", url = "${storage.service.base-url}")
public interface StorageServiceClient {
    record KnowledgeImageReadRequest(String tenantId, java.util.List<String> keys) {
    }

    record KnowledgeImageRead(String url, java.time.Instant expiresAt) {
    }

    @PostMapping("/api/v1/storage/internal/knowledge-images/read-urls")
    java.util.Map<String, KnowledgeImageRead> createKnowledgeImageReads(
            @RequestHeader("X-Internal-Service-Token") String token, @RequestBody KnowledgeImageReadRequest request);

    record KnowledgePdfReadRequest(String tenantId, String key) {
    }

    @PostMapping("/api/v1/storage/internal/knowledge-pdf/read-url")
    KnowledgePdfReadResponse createKnowledgePdfRead(
            @RequestHeader("X-Internal-Service-Token") String internalToken,
            @RequestBody KnowledgePdfReadRequest request);

    @DeleteMapping("/api/v1/storage/delete")
    void deleteFile(@RequestParam("key") String key);

    @GetMapping("/api/v1/storage/presigned-url")
    PresignedUrlResponse getPresignedUrl(@RequestParam("key") String key,
            @RequestParam("contentType") String contentType);

    @GetMapping("/api/v1/storage/download")
    byte[] downloadFile(@RequestParam("key") String key);

    @GetMapping("/api/v1/storage/internal/knowledge-pdf")
    byte[] downloadKnowledgePdf(
            @RequestHeader("X-Internal-Service-Token") String internalToken,
            @RequestParam("key") String key);

    @GetMapping("/api/v1/storage/internal/metadata")
    StorageObjectMetadataResponse getMetadata(
            @RequestHeader("X-Internal-Service-Token") String internalToken,
            @RequestParam("key") String key);
}
