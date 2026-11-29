package iuh.fit.storageservice.controller;

import iuh.fit.storageservice.service.S3Service;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import software.amazon.awssdk.services.s3.model.S3Exception;

@RestController
@RequestMapping("/api/v1/storage")
public class StorageController {
    private final S3Service s3Service;
    private final String internalToken;

    public StorageController(S3Service s3Service,
            @Value("${storage.internal-token:}") String internalToken) {
        this.s3Service = s3Service;
        this.internalToken = internalToken;
    }

    @GetMapping("/presigned-url")
    public ResponseEntity<?> getPresignedUrl(
            @RequestParam String key,
            @RequestParam String contentType) {
        try {
            System.out.println("KEY = " + key);
            System.out.println("TYPE = " + contentType);

            String url = s3Service.generatePresignedUrl(key, contentType);
            String fileUrl = s3Service.getFileUrl(key);

            return ResponseEntity.ok(Map.of(
                    "uploadUrl", url,
                    "fileUrl", fileUrl));
        } catch (Exception e) {
            throw new IllegalStateException("Could not create upload URL", e);
        }

    }

    @GetMapping("/presigned-upload")
    public ResponseEntity<?> getClientPresignedUpload(
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId,
            @RequestParam String folder,
            @RequestParam String fileName,
            @RequestParam String contentType) {
        try {
            return ResponseEntity.ok(s3Service.createClientUpload(folder, fileName, contentType, tenantId));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "INVALID_UPLOAD_REQUEST: The upload request is invalid", e);
        }
    }

    @DeleteMapping("/delete")
    public ResponseEntity<?> deleteFile(@RequestParam String key) {
        s3Service.deleteFile(key);
        return ResponseEntity.ok("Deleted");
    }

    @GetMapping("/internal/metadata")
    public ResponseEntity<?> getInternalMetadata(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String suppliedToken,
            @RequestParam String key) {
        if (!validInternalToken(suppliedToken)) {
            return ResponseEntity.status(401).body(Map.of("message", "Internal service authentication required"));
        }
        try {
            var metadata = s3Service.getObjectMetadata(key);
            return ResponseEntity.ok(Map.of(
                    "key", key,
                    "sizeBytes", metadata.contentLength(),
                    "contentType", metadata.contentType() == null ? "application/octet-stream" : metadata.contentType()));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "INVALID_STORAGE_KEY: The storage key is invalid", e);
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return ResponseEntity.notFound().build();
            }
            return ResponseEntity.status(502).body(Map.of("message", "Object storage metadata is unavailable"));
        }
    }

    private boolean validInternalToken(String suppliedToken) {
        if (internalToken == null || internalToken.isBlank() || suppliedToken == null) {
            return false;
        }
        return MessageDigest.isEqual(
                internalToken.getBytes(StandardCharsets.UTF_8),
                suppliedToken.getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/internal/knowledge-pdf")
    public ResponseEntity<byte[]> getInternalKnowledgePdf(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String suppliedToken,
            @RequestParam String key) {
        if (!validInternalToken(suppliedToken)) {
            return ResponseEntity.status(401).build();
        }
        if (!key.matches("knowledges/pdf/[A-Za-z0-9_-]{1,64}/[A-Za-z0-9_-][A-Za-z0-9_.-]{0,199}")) {
            return ResponseEntity.badRequest().build();
        }
        try {
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .body(s3Service.downloadKnowledgePdf(key));
        } catch (S3Exception e) {
            return ResponseEntity.status(e.statusCode() == 404 ? 404 : 502).build();
        } catch (java.io.IOException e) {
            return ResponseEntity.status(502).build();
        }
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadFile(@RequestParam("file") MultipartFile file,
            @RequestParam(value = "folder", required = false) String folder) {
        try {
            Map<String, String> res = s3Service.uploadFile(file, folder);
            return ResponseEntity.ok(Map.of(
                    "status", 200,
                    "message", "Upload success",
                    "data", res));
        } catch (Exception e) {
            throw new IllegalStateException("Could not upload file", e);
        }
    }
    @GetMapping("/download")
    public ResponseEntity<byte[]> downloadFile(@RequestParam String key) {
        try {
            byte[] content = s3Service.downloadFile(key);

            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .body(content);
        } catch (Exception e) {
            return ResponseEntity.notFound().build();
        }
    }
}
