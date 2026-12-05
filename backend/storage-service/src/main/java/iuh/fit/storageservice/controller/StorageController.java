package iuh.fit.storageservice.controller;

import iuh.fit.storageservice.service.ClientUploadKey;
import iuh.fit.storageservice.service.S3Service;
import iuh.fit.storageservice.service.S3Service.KnowledgePdfRead;
import iuh.fit.storageservice.service.S3Service.PrivateChatRead;
import iuh.fit.storageservice.service.S3Service.PrivateChatUpload;

import org.springframework.http.MediaType;
import org.springframework.http.CacheControl;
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
    private final PublicAssetUrls publicAssetUrls;

    public StorageController(S3Service s3Service,
            @Value("${storage.internal-token:}") String internalToken) {
        this(s3Service, internalToken, new PublicAssetUrls("", ""));
    }

    @org.springframework.beans.factory.annotation.Autowired
    public StorageController(S3Service s3Service,
            @Value("${storage.internal-token:}") String internalToken,
            PublicAssetUrls publicAssetUrls) {
        this.s3Service = s3Service;
        this.internalToken = internalToken;
        this.publicAssetUrls = publicAssetUrls;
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
                    "contentType",
                    metadata.contentType() == null ? "application/octet-stream" : metadata.contentType()));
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

    /** {@code size} is optional; when present it is checked against the limit for the content type. */
    public record PrivateChatUploadRequest(String tenantId, String fileName, String contentType, Long size) {
    }

    /**
     * Only {@code tenantId} and {@code key} are required. {@code contentType} and {@code fileName} should come
     * from the stored attachment; {@code legacy} lets pre-v2 keys through after the caller's own D6 checks.
     */
    public record PrivateChatReadRequest(String tenantId, String key, String contentType, String fileName,
                                         String disposition, Integer ttlSeconds, Boolean legacy) {
        S3Service.PrivateChatReadOptions options() {
            return new S3Service.PrivateChatReadOptions(contentType, fileName, disposition, ttlSeconds,
                    Boolean.TRUE.equals(legacy));
        }
    }

    private boolean validSigningToken(String suppliedToken) {
        return signingConfigured() && validInternalToken(suppliedToken);
    }

    /** Private-bucket features stay off until a real internal token is configured. */
    private boolean signingConfigured() {
        return internalToken != null && !internalToken.isBlank()
                && !"desk-internal-storage-token".equals(internalToken)
                && !"replace-with-a-long-random-service-token".equals(internalToken);
    }

    @PostMapping("/internal/chat-attachments/upload-url")
    public ResponseEntity<PrivateChatUpload> createPrivateChatUpload(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String suppliedToken,
            @RequestBody PrivateChatUploadRequest request) {
        if (!validSigningToken(suppliedToken)) {
            return ResponseEntity.status(401).build();
        }
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(s3Service.createPrivateChatUpload(request.tenantId(), request.fileName(),
                            request.contentType(), request.size()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @PostMapping("/internal/chat-attachments/read-url")
    public ResponseEntity<PrivateChatRead> createPrivateChatRead(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String suppliedToken,
            @RequestBody PrivateChatReadRequest request) {
        if (!validSigningToken(suppliedToken)) {
            return ResponseEntity.status(401).build();
        }
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(s3Service.createPrivateChatRead(request.tenantId(), request.key(), request.options()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
    }

    /** Bytes of a chat attachment, for channels that upload files instead of passing a URL. */
    @GetMapping("/internal/chat-attachments/object")
    public ResponseEntity<byte[]> getPrivateChatObject(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String suppliedToken,
            @RequestParam String tenantId,
            @RequestParam String key,
            @RequestParam(defaultValue = "false") boolean legacy) {
        if (!validSigningToken(suppliedToken)) {
            return ResponseEntity.status(401).build();
        }
        try {
            var object = s3Service.downloadPrivateChatObject(tenantId, key, legacy);
            MediaType type;
            try {
                type = MediaType.parseMediaType(object.contentType());
            } catch (org.springframework.util.InvalidMimeTypeException e) {
                type = MediaType.APPLICATION_OCTET_STREAM;
            }
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(type).body(object.bytes());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        } catch (S3Exception e) {
            return ResponseEntity.status(e.statusCode() == 404 ? 404 : 502).build();
        } catch (java.io.IOException e) {
            return ResponseEntity.status(502).build();
        }
    }

    /** {@code purpose} is {@code reply} (an agent's email attachment) or {@code template}. */
    public record EmailUploadRequest(String purpose, String fileName, String contentType, Long size) {
    }

    public record EmailTemplateReadRequest(java.util.List<String> keys) {
    }

    /**
     * Upload grant for files a dashboard user attaches to an email reply or template. The workspace comes from
     * {@code X-Tenant-Id}, which the API gateway has checked against the user's memberships.
     */
    @PostMapping("/email-uploads")
    public ResponseEntity<PrivateChatUpload> createEmailUpload(
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId,
            @RequestBody EmailUploadRequest request) {
        var area = "reply".equals(request.purpose()) ? ClientUploadKey.EmailArea.OUTBOUND
                : "template".equals(request.purpose()) ? ClientUploadKey.EmailArea.TEMPLATES : null;
        if (area == null || tenantId == null || tenantId.isBlank() || !signingConfigured()) {
            return ResponseEntity.badRequest().build();
        }
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(s3Service.createPrivateEmailUpload(tenantId, area, request.fileName(),
                            request.contentType(), request.size()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
    }

    /** Short-lived links for the workspace's email template files (preview in the template editor). */
    @PostMapping("/email-templates/read-urls")
    public ResponseEntity<Map<String, PrivateChatRead>> createEmailTemplateReads(
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId,
            @RequestBody EmailTemplateReadRequest request) {
        if (tenantId == null || tenantId.isBlank() || !signingConfigured()) {
            return ResponseEntity.badRequest().build();
        }
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(s3Service.createEmailTemplateReads(tenantId, request.keys()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
    }

    /** Server-side write of an inbound email attachment ({@code area=attachment}) or raw email ({@code raw}). */
    @PostMapping(value = "/internal/email-files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<S3Service.StoredEmailFile> storeEmailFile(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String suppliedToken,
            @RequestParam String tenantId,
            @RequestParam String area,
            @RequestParam("file") MultipartFile file) {
        if (!validSigningToken(suppliedToken)) {
            return ResponseEntity.status(401).build();
        }
        var emailArea = "attachment".equals(area) ? ClientUploadKey.EmailArea.ATTACHMENTS
                : "raw".equals(area) ? ClientUploadKey.EmailArea.RAW : null;
        if (emailArea == null) {
            return ResponseEntity.badRequest().build();
        }
        try {
            return ResponseEntity.ok(s3Service.storePrivateEmailFile(tenantId, emailArea,
                    file.getOriginalFilename(), file.getContentType(), file.getBytes()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        } catch (S3Exception | java.io.IOException e) {
            return ResponseEntity.status(502).build();
        }
    }

    /** {@code kind} is {@code avatar}, {@code brand} or {@code widget}. */
    public record PublicAssetUploadRequest(String kind, String fileName, String contentType, Long size) {
    }

    /** Upload grant plus {@code url}, the permanent address to save (avatar, brand or widget logo). */
    public record PublicAssetUpload(String key, String uploadUrl, java.time.Instant expiresAt,
                                    Map<String, java.util.List<String>> requiredHeaders, String url) {
    }

    /**
     * Avatars belong to the user ({@code X-User-Id}), logos to the workspace ({@code X-Tenant-Id}); both
     * headers are set or checked by the API gateway.
     */
    @PostMapping("/public-assets/upload-url")
    public ResponseEntity<PublicAssetUpload> createPublicAssetUpload(
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestBody PublicAssetUploadRequest request) {
        var kind = switch (request.kind() == null ? "" : request.kind()) {
            case "avatar" -> ClientUploadKey.PublicAssetKind.AVATAR;
            case "brand" -> ClientUploadKey.PublicAssetKind.BRAND;
            case "widget" -> ClientUploadKey.PublicAssetKind.WIDGET;
            default -> null;
        };
        String owner = kind == ClientUploadKey.PublicAssetKind.AVATAR ? userId : tenantId;
        if (kind == null || owner == null || owner.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        try {
            var grant = s3Service.createPublicAssetUpload(kind, owner, request.fileName(), request.contentType(),
                    request.size());
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new PublicAssetUpload(
                    grant.key(), grant.uploadUrl(), grant.expiresAt(), grant.requiredHeaders(),
                    publicAssetUrls.urlFor(grant.key())));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
    }

    /** {@code disposition} and {@code fileName} are optional; omitted they keep the inline viewer behaviour. */
    public record KnowledgePdfReadRequest(String tenantId, String key, String disposition, String fileName) {
        public KnowledgePdfReadRequest(String tenantId, String key) {
            this(tenantId, key, null, null);
        }

    }

    public record KnowledgeImageReadRequest(String tenantId, java.util.List<String> keys) {
    }

    /** {@code contentType} and {@code disposition} are optional; omitted the file is always downloaded. */
    public record KnowledgeAttachmentReadRequest(String tenantId, String contentId, String key, String fileName,
            String contentType, String disposition) {
        public KnowledgeAttachmentReadRequest(String tenantId, String contentId, String key, String fileName) {
            this(tenantId, contentId, key, fileName, null, null);
        }
    }

    public record KnowledgeVideoRequest(String tenantId, String contentId, String key, long size) {}

    @PostMapping("/internal/knowledge-videos/upload-url")
    public ResponseEntity<?> uploadKnowledgeVideo(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
            @RequestBody KnowledgeVideoRequest request) {
        if (!validSigningToken(token)) return ResponseEntity.status(401).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(s3Service.createKnowledgeVideoUpload(
                request.tenantId(), request.contentId(), request.key(), request.size()));
    }

    @PostMapping("/internal/knowledge-videos/verify")
    public ResponseEntity<Boolean> verifyKnowledgeVideo(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
            @RequestBody KnowledgeVideoRequest request) {
        if (!validSigningToken(token)) return ResponseEntity.status(401).build();
        try {
            return ResponseEntity.ok(s3Service.verifyKnowledgeVideo(
                    request.tenantId(), request.contentId(), request.key(), request.size()));
        } catch (software.amazon.awssdk.services.s3.model.S3Exception e) {
            if (e.statusCode() == 404) return ResponseEntity.ok(false);
            throw e;
        }
    }

    @PostMapping("/internal/knowledge-videos/read-url")
    public ResponseEntity<PrivateChatRead> readKnowledgeVideo(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
            @RequestBody KnowledgeVideoRequest request) {
        if (!validSigningToken(token)) return ResponseEntity.status(401).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(s3Service.createKnowledgeVideoRead(
                request.tenantId(), request.contentId(), request.key()));
    }

    @PostMapping(path = "/internal/knowledge-attachments", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public ResponseEntity<Void> storeKnowledgeAttachment(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
            @RequestParam String tenantId, @RequestParam String contentId, @RequestParam String key,
            @RequestBody byte[] bytes) {
        if (!validSigningToken(token)) return ResponseEntity.status(401).build();
        s3Service.storeKnowledgeAttachment(tenantId, contentId, key, bytes);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/internal/knowledge-attachments/read-url")
    public ResponseEntity<PrivateChatRead> readKnowledgeAttachment(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
            @RequestBody KnowledgeAttachmentReadRequest request) {
        if (!validSigningToken(token)) return ResponseEntity.status(401).build();
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(s3Service.createKnowledgeAttachmentRead(
                    request.tenantId(), request.contentId(), request.key(), request.fileName(),
                    request.contentType(), request.disposition()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @DeleteMapping("/internal/knowledge-attachments")
    public ResponseEntity<Void> deleteKnowledgeAttachment(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String token,
            @RequestParam String tenantId, @RequestParam String contentId, @RequestParam String key) {
        if (!validSigningToken(token)) return ResponseEntity.status(401).build();
        s3Service.deleteKnowledgeAttachment(tenantId, contentId, key);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/internal/knowledge-images/read-urls")
    public ResponseEntity<Map<String, S3Service.KnowledgeImageRead>> createKnowledgeImageReads(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String suppliedToken,
            @RequestBody KnowledgeImageReadRequest request) {
        if (!validSigningToken(suppliedToken)) return ResponseEntity.status(401).build();
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(s3Service.createKnowledgeImageReads(request.tenantId(), request.keys()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @PostMapping("/internal/knowledge-pdf/read-url")
    public ResponseEntity<KnowledgePdfRead> createKnowledgePdfRead(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String suppliedToken,
            @RequestBody KnowledgePdfReadRequest request) {
        if (!validSigningToken(suppliedToken)) {
            return ResponseEntity.status(401).build();
        }
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(s3Service.createKnowledgePdfRead(request.tenantId(), request.key(),
                            request.disposition(), request.fileName()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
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
