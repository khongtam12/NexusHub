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
        if (ClientUploadKey.isPrivateChatNamespace(key)) {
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
        ClientUploadKey.requireKnowledgePdfKey(tenantId, key);
        var object = GetObjectRequest.builder().bucket(bucketName).key(key)
                .responseContentType("application/pdf")
                .responseContentDisposition("inline")
                .responseCacheControl("private, no-store").build();
        var signed = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(KNOWLEDGE_PDF_URL_TTL).getObjectRequest(object).build());
        return new KnowledgePdfRead(signed.url().toString(), signed.expiration());
    }

    public PrivateChatUpload createPrivateChatUpload(String tenantId, String fileName, String contentType) {
        return createPrivateChatUpload(tenantId, fileName, contentType, null);
    }

    public PrivateChatUpload createPrivateChatUpload(String tenantId, String fileName, String requestedType,
                                                     Long size) {
        String contentType = ChatAttachmentPolicy.requireUpload(requestedType, size);
        String key = ClientUploadKey.privateChat(tenantId, fileName);
        var object = PutObjectRequest.builder().bucket(bucketName).key(key).contentType(contentType)
                .overrideConfiguration(config -> config.putHeader("If-None-Match", "*")).build();
        var signed = s3Presigner.presignPutObject(PutObjectPresignRequest.builder()
                .signatureDuration(PRIVATE_CHAT_URL_TTL).putObjectRequest(object).build());
        Map<String, List<String>> headers = new HashMap<>(signed.signedHeaders());
        headers.keySet().removeIf("host"::equalsIgnoreCase);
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

    public record PrivateChatObject(byte[] bytes, String contentType) {}

    /** Downloads a chat attachment for services that must send bytes (Telegram, Zalo Bot, email). */
    public PrivateChatObject downloadPrivateChatObject(String tenantId, String key, boolean legacy)
            throws java.io.IOException {
        ClientUploadKey.requireReadableChatKey(tenantId, key, legacy);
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
        if (ClientUploadKey.isPrivateChatNamespace(key)) {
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
        if (ClientUploadKey.isPrivateChatNamespace(key)) {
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
