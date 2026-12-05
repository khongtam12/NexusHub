package iuh.fit.storageservice.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.io.InputStream;
import java.net.URLEncoder;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.UUID;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.springframework.util.StringUtils.cleanPath;
import static org.springframework.util.StringUtils.hasText;

@Service
public class S3Service {
    private static final Duration PRIVATE_CHAT_URL_TTL = Duration.ofMinutes(5);
    private static final Duration KNOWLEDGE_PDF_URL_TTL = Duration.ofMinutes(5);
private final S3Presigner s3Presigner;
private final S3Client s3Client;
@Value("${AWS_BUCKET}")
private  String bucketName ;

    public S3Service(S3Presigner s3Presigner, S3Client s3Client) {
        this.s3Presigner = s3Presigner;
        this.s3Client = s3Client;
    }


    public String generatePresignedUrl(String key, String contentType) {
        if (ClientUploadKey.isPrivateChatNamespace(key) || ClientUploadKey.isKnowledgeAttachmentNamespace(key)) {
            throw new IllegalArgumentException("Reserved upload key");
        }
        PutObjectRequest objectRequest=PutObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .contentType(contentType)
                .build();
        PutObjectPresignRequest presignRequest=PutObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(10))
                .putObjectRequest(objectRequest).build();
        PresignedPutObjectRequest presignedRequest =s3Presigner.presignPutObject(presignRequest);
        return  presignedRequest.url().toString();


    }
    public Map<String, String> createClientUpload(String folder, String fileName, String contentType, String tenantId) {
        String key = ClientUploadKey.forClient(folder, fileName, tenantId);
        return Map.of(
                "uploadUrl", generatePresignedUrl(key, contentType),
                "fileUrl", getFileUrl(key),
                "key", key);
    }

    public record PrivateChatUpload(String key, String uploadUrl, Instant expiresAt,
                                    Map<String, List<String>> requiredHeaders) {}

    public record PrivateChatRead(String url, Instant expiresAt) {}

    public record KnowledgePdfRead(String url, Instant expiresAt) {}

    public record KnowledgeImageRead(String url, Instant expiresAt) {}

    public void storeKnowledgeAttachment(String tenantId, String contentId, String key, byte[] bytes) {
        ClientUploadKey.requireKnowledgeAttachmentKey(tenantId, contentId, key);
        if (bytes == null || bytes.length < 1 || bytes.length > 5 * 1024 * 1024) {
            throw new IllegalArgumentException("Attachment must be at most 5 MiB");
        }
        s3Client.putObject(PutObjectRequest.builder().bucket(bucketName).key(key)
                .contentType("application/octet-stream").build(), RequestBody.fromBytes(bytes));
    }

    /**
     * Knowledge files a browser may open in place. Mirrors knowledge-service's {@code FileTypeSniffer}
     * but is enforced here too: whatever the caller asks, any other type is served as a download.
     */
    static final java.util.Set<String> KNOWLEDGE_INLINE_TYPES = java.util.Set.of(
            "application/pdf", "image/png", "image/jpeg", "image/gif", "image/webp", "text/plain; charset=utf-8");

    public PrivateChatRead createKnowledgeAttachmentRead(String tenantId, String contentId, String key, String fileName) {
        return createKnowledgeAttachmentRead(tenantId, contentId, key, fileName, null, null);
    }

    /**
     * @param contentType the type knowledge-service detected from the file bytes, or {@code null}
     * @param disposition {@code inline} to open in the browser, {@code attachment} or {@code null} to
     *                    download; {@code inline} is honoured only for {@link #KNOWLEDGE_INLINE_TYPES}
     */
    public PrivateChatRead createKnowledgeAttachmentRead(String tenantId, String contentId, String key, String fileName,
            String contentType, String disposition) {
        ClientUploadKey.requireKnowledgeAttachmentKey(tenantId, contentId, key);
        boolean inline = wantsKnowledgeInline(disposition) && contentType != null
                && KNOWLEDGE_INLINE_TYPES.contains(contentType);
        String responseType = inline ? contentType : "application/octet-stream";
        var request = GetObjectRequest.builder().bucket(bucketName).key(key)
                .responseContentType(responseType)
                .responseContentDisposition(ChatAttachmentPolicy.dispositionHeader(
                        inline ? "inline" : "attachment", fileName))
                .responseCacheControl("private, no-store").build();
        var signed = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                .getObjectRequest(request).signatureDuration(Duration.ofMinutes(5)).build());
        return new PrivateChatRead(signed.url().toString(), signed.expiration());
    }

    public void deleteKnowledgeAttachment(String tenantId, String contentId, String key) {
        ClientUploadKey.requireKnowledgeAttachmentKey(tenantId, contentId, key);
        s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucketName).key(key).build());
    }

    public PrivateChatUpload createKnowledgeVideoUpload(String tenantId, String contentId, String key, long size) {
        ClientUploadKey.requireKnowledgeAttachmentKey(tenantId, contentId, key);
        if (size < 1 || size > 200L * 1024 * 1024) throw new IllegalArgumentException("Invalid MP4 size");
        return presignPrivateUpload(key, "video/mp4", Duration.ofMinutes(15), size);
    }

    public boolean verifyKnowledgeVideo(String tenantId, String contentId, String key, long size) {
        ClientUploadKey.requireKnowledgeAttachmentKey(tenantId, contentId, key);
        var metadata = getObjectMetadata(key);
        if (size < 12 || size > 200L * 1024 * 1024 || metadata.contentLength() != size
                || !"video/mp4".equals(metadata.contentType())) return false;
        var header = s3Client.getObjectAsBytes(GetObjectRequest.builder().bucket(bucketName).key(key)
                .range("bytes=0-11").build()).asByteArray();
        return header.length == 12 && header[4] == 'f' && header[5] == 't' && header[6] == 'y' && header[7] == 'p';
    }

    public PrivateChatRead createKnowledgeVideoRead(String tenantId, String contentId, String key) {
        ClientUploadKey.requireKnowledgeAttachmentKey(tenantId, contentId, key);
        var request = GetObjectRequest.builder().bucket(bucketName).key(key)
                .responseContentType("video/mp4").responseContentDisposition("inline")
                .responseCacheControl("private, no-store").build();
        var signed = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                .getObjectRequest(request).signatureDuration(Duration.ofMinutes(15)).build());
        return new PrivateChatRead(signed.url().toString(), signed.expiration());
    }

    public Map<String, KnowledgeImageRead> createKnowledgeImageReads(String tenantId, List<String> keys) {
        if (tenantId == null || !tenantId.matches("[A-Za-z0-9_-]{1,64}")
                || keys == null || keys.isEmpty() || keys.size() > 25) {
            throw new IllegalArgumentException("Invalid workspace image request");
        }
        var pattern = java.util.regex.Pattern.compile("knowledge/" + tenantId
                + "/[0-9a-f]{64}\\.(png|jpg|gif|webp)");
        Map<String, KnowledgeImageRead> results = new HashMap<>();
        for (String key : keys) {
            if (key == null) throw new IllegalArgumentException("Missing workspace image key");
            var match = pattern.matcher(key);
            if (!match.matches()) throw new IllegalArgumentException("Invalid workspace image key");
            String type = "image/" + ("jpg".equals(match.group(1)) ? "jpeg" : match.group(1));
            var object = GetObjectRequest.builder().bucket(bucketName).key(key)
                    .responseContentType(type).responseContentDisposition("inline")
                    .responseCacheControl("private, no-store").build();
            var signed = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofMinutes(5)).getObjectRequest(object).build());
            results.put(key, new KnowledgeImageRead(signed.url().toString(), signed.expiration()));
        }
        return results;
    }

    public KnowledgePdfRead createKnowledgePdfRead(String tenantId, String key) {
        return createKnowledgePdfRead(tenantId, key, null, null);
    }

    /**
     * @param disposition {@code inline} (default) to open in the browser or {@code attachment} to download
     * @param fileName    name offered to the browser, or {@code null}
     */
    public KnowledgePdfRead createKnowledgePdfRead(String tenantId, String key, String disposition, String fileName) {
        ClientUploadKey.requireKnowledgePdfKey(tenantId, key);
        boolean inline = disposition == null || wantsKnowledgeInline(disposition);
        var object = GetObjectRequest.builder().bucket(bucketName).key(key)
                .responseContentType("application/pdf")
                .responseContentDisposition(ChatAttachmentPolicy.dispositionHeader(
                        inline ? "inline" : "attachment", fileName))
                .responseCacheControl("private, no-store").build();
        var signed = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(KNOWLEDGE_PDF_URL_TTL).getObjectRequest(object).build());
        return new KnowledgePdfRead(signed.url().toString(), signed.expiration());
    }

    private static boolean wantsKnowledgeInline(String disposition) {
        if (disposition == null || "attachment".equalsIgnoreCase(disposition)) {
            return false;
        }
        if ("inline".equalsIgnoreCase(disposition)) {
            return true;
        }
        throw new IllegalArgumentException("Unsupported content disposition");
    }

    public PrivateChatUpload createPrivateChatUpload(String tenantId, String fileName, String contentType) {
        return createPrivateChatUpload(tenantId, fileName, contentType, null);
    }

    public PrivateChatUpload createPrivateChatUpload(String tenantId, String fileName, String requestedType,
                                                     Long size) {
        String contentType = ChatAttachmentPolicy.requireUpload(requestedType, size);
        return presignPrivateUpload(ClientUploadKey.privateChat(tenantId, fileName), contentType);
    }

    /** Browser upload of an email reply attachment or an email template file (same allowlist as chat). */
    public PrivateChatUpload createPrivateEmailUpload(String tenantId, ClientUploadKey.EmailArea area,
                                                      String fileName, String requestedType, Long size) {
        if (area != ClientUploadKey.EmailArea.OUTBOUND && area != ClientUploadKey.EmailArea.TEMPLATES) {
            throw new IllegalArgumentException("Browsers may only upload reply and template files");
        }
        String contentType = ChatAttachmentPolicy.requireUpload(requestedType, size);
        return presignPrivateUpload(ClientUploadKey.privateEmail(area, tenantId, fileName), contentType);
    }

    public static final long MAX_PUBLIC_ASSET_BYTES = 5L * 1024 * 1024;
    private static final java.util.Set<String> PUBLIC_ASSET_TYPES =
            java.util.Set.of("image/png", "image/jpeg", "image/webp", "image/gif");
    private static final Duration PUBLIC_ASSET_URL_TTL = Duration.ofHours(1);

    /** Upload grant for an avatar or logo: raster images only (no SVG), at most 5 MiB. */
    public PrivateChatUpload createPublicAssetUpload(ClientUploadKey.PublicAssetKind kind, String owner,
                                                     String fileName, String requestedType, Long size) {
        String contentType = ChatAttachmentPolicy.normalize(requestedType);
        if (contentType == null || !PUBLIC_ASSET_TYPES.contains(contentType)) {
            throw new IllegalArgumentException("Only PNG, JPEG, WebP and GIF images are allowed");
        }
        if (size == null || size < 1 || size > MAX_PUBLIC_ASSET_BYTES) {
            throw new IllegalArgumentException("Image must be at most 5 MiB");
        }
        return presignPrivateUpload(ClientUploadKey.publicAsset(kind, owner, fileName), contentType);
    }

    /**
     * Read link for a public asset key. Used by the redirect endpoint until the bucket serves {@code public/*}
     * itself (plan decision D1). The object's type was fixed to an image when the upload was signed.
     */
    public PrivateChatRead createPublicAssetRead(String key) {
        if (!ClientUploadKey.isPublicAssetKey(key)) {
            throw new IllegalArgumentException("Invalid public asset key");
        }
        var object = GetObjectRequest.builder().bucket(bucketName).key(key)
                .responseContentDisposition("inline").responseCacheControl("public, max-age=3600").build();
        var signed = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(PUBLIC_ASSET_URL_TTL).getObjectRequest(object).build());
        return new PrivateChatRead(signed.url().toString(), signed.expiration());
    }

    private PrivateChatUpload presignPrivateUpload(String key, String contentType) {
        return presignPrivateUpload(key, contentType, PRIVATE_CHAT_URL_TTL, null);
    }

    private PrivateChatUpload presignPrivateUpload(String key, String contentType, Duration ttl, Long size) {
        var object = PutObjectRequest.builder().bucket(bucketName).key(key).contentType(contentType)
                .overrideConfiguration(config -> config.putHeader("If-None-Match", "*"));
        if (size != null) object.contentLength(size);
        var signed = s3Presigner.presignPutObject(PutObjectPresignRequest.builder()
                .signatureDuration(ttl).putObjectRequest(object.build()).build());
        Map<String, List<String>> headers = new HashMap<>(signed.signedHeaders());
        if (size != null && headers.entrySet().stream().noneMatch(e -> "content-length".equalsIgnoreCase(e.getKey())
                && List.of(size.toString()).equals(e.getValue()))) {
            throw new IllegalStateException("Upload length was not signed");
        }
        headers.keySet().removeIf("host"::equalsIgnoreCase);
        // The browser supplies Content-Length from the File body.
        headers.keySet().removeIf("content-length"::equalsIgnoreCase);
        if (headers.entrySet().stream().noneMatch(entry -> "If-None-Match".equalsIgnoreCase(entry.getKey())
                && List.of("*").equals(entry.getValue()))) {
            throw new IllegalStateException("Conditional upload header was not signed");
        }
        return new PrivateChatUpload(key, signed.url().toString(), signed.expiration(), Map.copyOf(headers));
    }

    public PrivateChatRead createPrivateChatRead(String tenantId, String key) {
        ClientUploadKey.requirePrivateChatKey(tenantId, key);
        var object = GetObjectRequest.builder().bucket(bucketName).key(key).build();
        var signed = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(PRIVATE_CHAT_URL_TTL).getObjectRequest(object).build());
        return new PrivateChatRead(signed.url().toString(), signed.expiration());
    }

    /**
     * Read options for a chat attachment link. Every field is optional: {@code contentType} and
     * {@code fileName} come from the caller's stored record, {@code disposition} is {@code inline} or
     * {@code attachment}, and {@code legacy} allows pre-v2 keys (plan decision D6, enforced by the caller).
     */
    public record PrivateChatReadOptions(String contentType, String fileName, String disposition,
                                         Integer ttlSeconds, boolean legacy) {
        public static final PrivateChatReadOptions DEFAULT = new PrivateChatReadOptions(null, null, null, null, false);
    }

    public PrivateChatRead createPrivateChatRead(String tenantId, String key, PrivateChatReadOptions options) {
        PrivateChatReadOptions read = options == null ? PrivateChatReadOptions.DEFAULT : options;
        ClientUploadKey.requireReadableChatKey(tenantId, key, read.legacy());
        Duration ttl = ChatAttachmentPolicy.readTtl(read.ttlSeconds());
        var object = GetObjectRequest.builder().bucket(bucketName).key(key)
                .responseCacheControl("private, no-store");
        if (read.contentType() != null || read.disposition() != null || read.fileName() != null) {
            String type = ChatAttachmentPolicy.responseContentType(read.contentType());
            object.responseContentType(type)
                    .responseContentDisposition(
                            ChatAttachmentPolicy.contentDisposition(read.disposition(), type, read.fileName()));
        }
        var signed = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(ttl).getObjectRequest(object.build()).build());
        return new PrivateChatRead(signed.url().toString(), signed.expiration());
    }

    /**
     * Read links for email template files, which every member of the workspace may see. Only template keys
     * are accepted: inbound and reply files are read through message-service, which checks the conversation.
     */
    public Map<String, PrivateChatRead> createEmailTemplateReads(String tenantId, List<String> keys) {
        if (keys == null || keys.isEmpty() || keys.size() > 50) {
            throw new IllegalArgumentException("Invalid template file request");
        }
        Map<String, PrivateChatRead> results = new HashMap<>();
        for (String key : keys) {
            if (!ClientUploadKey.isPrivateEmailKey(tenantId, key, ClientUploadKey.EmailArea.TEMPLATES)) {
                throw new IllegalArgumentException("Invalid template file key");
            }
            var object = GetObjectRequest.builder().bucket(bucketName).key(key)
                    .responseCacheControl("private, no-store").build();
            var signed = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                    .signatureDuration(PRIVATE_CHAT_URL_TTL).getObjectRequest(object).build());
            results.put(key, new PrivateChatRead(signed.url().toString(), signed.expiration()));
        }
        return results;
    }

    public record StoredEmailFile(String key, String contentType, long size) {}

    /**
     * Server-side write of an inbound email attachment or a raw email. Customers may send any type; reading
     * goes through {@link ChatAttachmentPolicy#responseContentType}, which serves risky types as downloads.
     */
    public StoredEmailFile storePrivateEmailFile(String tenantId, ClientUploadKey.EmailArea area, String fileName,
                                                 String requestedType, byte[] bytes) {
        if (area != ClientUploadKey.EmailArea.ATTACHMENTS && area != ClientUploadKey.EmailArea.RAW) {
            throw new IllegalArgumentException("Only inbound attachments and raw emails are stored by the server");
        }
        if (bytes == null || bytes.length == 0 || bytes.length > ChatAttachmentPolicy.MAX_DOWNLOAD_BYTES) {
            throw new IllegalArgumentException("Email file is empty or too large");
        }
        String key = ClientUploadKey.privateEmail(area, tenantId, fileName);
        String contentType = storedContentType(requestedType);
        s3Client.putObject(PutObjectRequest.builder().bucket(bucketName).key(key).contentType(contentType)
                        .overrideConfiguration(config -> config.putHeader("If-None-Match", "*")).build(),
                RequestBody.fromBytes(bytes));
        return new StoredEmailFile(key, contentType, bytes.length);
    }

    static String storedContentType(String requestedType) {
        String type = ChatAttachmentPolicy.normalize(requestedType);
        return type != null && type.matches("[a-z0-9][a-z0-9!#$&^_.+-]{0,126}/[a-z0-9][a-z0-9!#$&^_.+-]{0,126}")
                ? type : "application/octet-stream";
    }

    public record PrivateChatObject(byte[] bytes, String contentType) {}

    /** Downloads a chat attachment for services that must send bytes (Telegram, Zalo Bot, email). */
    public PrivateChatObject downloadPrivateChatObject(String tenantId, String key, boolean legacy)
            throws java.io.IOException {
        // Avatars and logos are public by design, so they need no workspace check.
        if (!ClientUploadKey.isPublicAssetKey(key)) {
            ClientUploadKey.requireReadableChatKey(tenantId, key, legacy);
        }
        var request = GetObjectRequest.builder().bucket(bucketName).key(key).build();
        try (var stream = s3Client.getObject(request)) {
            Long length = stream.response().contentLength();
            if (length == null || length < 0 || length > ChatAttachmentPolicy.MAX_DOWNLOAD_BYTES) {
                stream.abort();
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.PAYLOAD_TOO_LARGE,
                        "Attachment exceeds the download size limit");
            }
            byte[] bytes = stream.readNBytes(length.intValue());
            if (bytes.length != length || stream.read() != -1) {
                stream.abort();
                throw new java.io.IOException("Unexpected attachment download length");
            }
            String type = stream.response().contentType();
            return new PrivateChatObject(bytes, hasText(type) ? type : "application/octet-stream");
        }
    }

    public String getFileUrl(String key) {
        return s3Client.utilities()
                .getUrl(builder -> builder.bucket(bucketName).key(key))
                .toExternalForm();
    }
    public void deleteFile(String key) {
        if (ClientUploadKey.isPrivateChatNamespace(key) || ClientUploadKey.isKnowledgeAttachmentNamespace(key)) {
            throw new IllegalArgumentException("Reserved attachment key");
        }
        DeleteObjectRequest request = DeleteObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .build();

        s3Client.deleteObject(request);
    }

    public HeadObjectResponse getObjectMetadata(String key) {
        if (!hasText(key)) {
            throw new IllegalArgumentException("Storage key is required");
        }
        return s3Client.headObject(HeadObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .build());
    }

    public Map<String, String> uploadFile(MultipartFile file, String folder) {
        String originalFilename = file.getOriginalFilename() != null ?
               cleanPath(file.getOriginalFilename()) : "file";
        String objectKey = buildObjectKey(originalFilename, folder);

        String contentType = hasText(file.getContentType())
                ? file.getContentType()
                : "application/octet-stream";

        Map<String, String> metadata = new HashMap<>();
        metadata.put("original-filename", URLEncoder.encode(originalFilename, UTF_8));

        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(objectKey)
                .contentType(contentType)
                .metadata(metadata)
                .build();

        try (InputStream inputStream = file.getInputStream()) {
            s3Client.putObject(putObjectRequest, RequestBody.fromInputStream(inputStream, file.getSize()));
        } catch (java.io.IOException | S3Exception e) {
            e.printStackTrace();
            System.err.println("S3 Upload Failed: " + e.getMessage());
            throw new RuntimeException("FILE_UPLOAD_FAILED");
        }

        String fileUrl = s3Client.utilities()
                .getUrl(builder -> builder.bucket(bucketName).key(objectKey))
                .toExternalForm();

        return java.util.Map.of(
            "id", objectKey,
            "url", fileUrl,
            "fileName", originalFilename
        );
    }

    private String buildObjectKey(String originalFilename, String folder) {
        String extension = "";
        int extensionIndex = originalFilename.lastIndexOf('.');
        if (extensionIndex >= 0 && extensionIndex < originalFilename.length() - 1) {
            extension = originalFilename.substring(extensionIndex);
        }
        String safeFolder = sanitizeFolder(folder);
        return safeFolder + "/" + UUID.randomUUID() + extension;
    }

    private String sanitizeFolder(String folder) {
        if (!hasText(folder)) return "applications";
        String cleaned = folder.trim().replaceAll("[^a-zA-Z0-9_-]", "");
        return hasText(cleaned) ? cleaned : "applications";
    }


    public byte[] downloadFile(String key) {
        if (ClientUploadKey.isPrivateChatNamespace(key) || ClientUploadKey.isPrivateEmailNamespace(key)
                || ClientUploadKey.isKnowledgeAttachmentNamespace(key)) {
            throw new IllegalArgumentException("Reserved attachment key");
        }
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Storage key is required");
        }

        GetObjectRequest request = GetObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .build();

        return s3Client.getObjectAsBytes(request).asByteArray();
    }

    public byte[] downloadKnowledgePdf(String key) throws java.io.IOException {
        final int limit = 100 * 1024 * 1024;
        var request = GetObjectRequest.builder().bucket(bucketName).key(key).build();
        try (var stream = s3Client.getObject(request)) {
            Long length = stream.response().contentLength();
            if (length == null || length < 0 || length > limit) {
                stream.abort();
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.PAYLOAD_TOO_LARGE, "PDF exceeds the download size limit");
            }
            byte[] bytes = stream.readNBytes(length.intValue());
            if (bytes.length != length || stream.read() != -1) {
                stream.abort();
                throw new java.io.IOException("Unexpected PDF download length");
            }
            return bytes;
        }
    }

}
