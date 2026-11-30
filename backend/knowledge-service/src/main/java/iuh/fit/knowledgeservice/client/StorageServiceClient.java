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
    record KnowledgeVideoRequest(String tenantId, String contentId, String key, long size) {}
    record KnowledgeVideoUpload(String key, String uploadUrl, java.time.Instant expiresAt,
                                java.util.Map<String, java.util.List<String>> requiredHeaders) {}

    @PostMapping("/api/v1/storage/internal/knowledge-videos/upload-url")
    KnowledgeVideoUpload createKnowledgeVideoUpload(@RequestHeader("X-Internal-Service-Token") String token,
            @RequestBody KnowledgeVideoRequest request);

    @PostMapping("/api/v1/storage/internal/knowledge-videos/verify")
    boolean verifyKnowledgeVideo(@RequestHeader("X-Internal-Service-Token") String token,
            @RequestBody KnowledgeVideoRequest request);

    @PostMapping("/api/v1/storage/internal/knowledge-videos/read-url")
    KnowledgePdfReadResponse readKnowledgeVideo(@RequestHeader("X-Internal-Service-Token") String token,
            @RequestBody KnowledgeVideoRequest request);

    record KnowledgeAttachmentReadRequest(String tenantId, String contentId, String key, String fileName) {}

    @PostMapping(value = "/api/v1/storage/internal/knowledge-attachments", consumes = "application/octet-stream")
    void storeKnowledgeAttachment(@RequestHeader("X-Internal-Service-Token") String token,
            @RequestParam("tenantId") String tenantId, @RequestParam("contentId") String contentId,
            @RequestParam("key") String key, @RequestBody byte[] bytes);

    @PostMapping("/api/v1/storage/internal/knowledge-attachments/read-url")
    KnowledgePdfReadResponse readKnowledgeAttachment(@RequestHeader("X-Internal-Service-Token") String token,
            @RequestBody KnowledgeAttachmentReadRequest request);

    @DeleteMapping("/api/v1/storage/internal/knowledge-attachments")
    void deleteKnowledgeAttachment(@RequestHeader("X-Internal-Service-Token") String token,
            @RequestParam("tenantId") String tenantId, @RequestParam("contentId") String contentId,
            @RequestParam("key") String key);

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
