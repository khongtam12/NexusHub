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

import java.io.InputStream;
import java.net.URLEncoder;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.springframework.util.StringUtils.cleanPath;
import static org.springframework.util.StringUtils.hasText;

@Service
public class S3Service {
private final S3Presigner s3Presigner;
private final S3Client s3Client;
@Value("${AWS_BUCKET}")
private  String bucketName ;

    public S3Service(S3Presigner s3Presigner, S3Client s3Client) {
        this.s3Presigner = s3Presigner;
        this.s3Client = s3Client;
    }


    public String generatePresignedUrl(String key, String contentType) {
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

    public String getFileUrl(String key) {
        return s3Client.utilities()
                .getUrl(builder -> builder.bucket(bucketName).key(key))
                .toExternalForm();
    }
    public void deleteFile(String key) {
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
