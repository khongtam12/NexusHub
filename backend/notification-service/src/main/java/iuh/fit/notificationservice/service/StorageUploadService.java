package iuh.fit.notificationservice.service;

import iuh.fit.notificationservice.client.StorageClient;
import iuh.fit.notificationservice.dto.StorageUploadResponse;
import iuh.fit.notificationservice.dto.StorageUploadResult;
import iuh.fit.notificationservice.util.ByteArrayMultipartFile;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Stores and reads email files.
 * <p>
 * With {@code CHAT_PRIVATE_ATTACHMENTS_ENABLED} and a real {@code STORAGE_INTERNAL_TOKEN}, inbound files go
 * to the private bucket under {@code email/attachments/v2/{tenant}/} (raw emails under {@code email/raw/v2/})
 * and no public URL is kept. Files are read back by key for the tenant that sends the email, so a key that
 * belongs to another workspace is refused by storage-service.
 */
@Service
@Slf4j
public class StorageUploadService {

    private static final List<String> PRIVATE_PREFIXES = List.of(
            "email/attachments/v2/", "email/outbound/v2/", "email/templates/v2/", "chat/attachments/v2/");
    private static final Set<String> PLACEHOLDER_TOKENS =
            Set.of("desk-internal-storage-token", "replace-with-a-long-random-service-token");

    private final StorageClient storageClient;
    private final String internalToken;
    private final boolean privateMode;

    public StorageUploadService(StorageClient storageClient,
                                @Value("${storage.internal-token:}") String internalToken,
                                @Value("${chat.private-attachments.enabled:false}") boolean privateEnabled) {
        this.storageClient = storageClient;
        this.internalToken = internalToken == null ? "" : internalToken.trim();
        boolean tokenConfigured = !this.internalToken.isEmpty() && !PLACEHOLDER_TOKENS.contains(this.internalToken);
        if (privateEnabled && !tokenConfigured) {
            log.warn("[StorageUploadService] CHAT_PRIVATE_ATTACHMENTS_ENABLED is on but STORAGE_INTERNAL_TOKEN "
                    + "is not set; email files keep using the legacy public upload");
        }
        this.privateMode = privateEnabled && tokenConfigured;
    }

    public boolean privateMode() {
        return privateMode;
    }

    /** Inbound email attachment. In private mode the result has the key as {@code id} and an empty URL. */
    public StorageUploadResult uploadInboundAttachment(String tenantId, byte[] content, String fileName,
                                                       String mimeType) {
        return privateMode
                ? storePrivate(tenantId, "attachment", content, fileName, mimeType)
                : upload(content, fileName, mimeType, "email-attachments");
    }

    /** Raw {@code .eml} copy of an email that could not be processed. */
    public StorageUploadResult archiveRawEmail(String tenantId, byte[] content, String fileName) {
        return privateMode
                ? storePrivate(tenantId, "raw", content, fileName, "message/rfc822")
                : upload(content, fileName, "message/rfc822", "email-raw");
    }

    private StorageUploadResult storePrivate(String tenantId, String area, byte[] content, String fileName,
                                             String mimeType) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException("Tenant is required to store an email file");
        }
        StorageClient.StoredEmailFile stored = storageClient.storeEmailFile(internalToken, tenantId, area,
                new ByteArrayMultipartFile(content, "file", fileName, safeMimeType(mimeType)));
        if (stored == null || stored.key() == null || stored.key().isBlank()) {
            throw new IllegalStateException("Storage did not return a key for the email file");
        }
        return new StorageUploadResult(stored.key(), "", fileName);
    }

    public StorageUploadResult upload(byte[] content, String fileName, String mimeType, String folder) {
        MultipartFile multipartFile = new ByteArrayMultipartFile(content, "file", fileName, safeMimeType(mimeType));

        StorageUploadResponse response = storageClient.uploadFile(multipartFile, folder);
        if (response == null || response.getData() == null) {
            throw new IllegalStateException("Storage upload response missing data");
        }

        StorageUploadResult result = response.getData();
        log.info("[StorageUploadService] Uploaded file={}, key={}", result.getFileName(), result.getId());
        return result;
    }

    /**
     * Bytes of a file to attach to an outgoing email from {@code tenantId}.
     * <ul>
     *   <li>Private keys are read through the internal endpoint, which only serves the tenant's own files.</li>
     *   <li>Legacy keys have no tenant check. In private mode only the tenant's own legacy template folder
     *       ({@code email/templates/{tenant}/...}) is still accepted, for templates saved before the switch.</li>
     * </ul>
     */
    public byte[] downloadAttachment(String tenantId, String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new IllegalArgumentException("Attachment storageKey is required");
        }
        if (isPrivateKey(storageKey)) {
            if (internalToken.isEmpty() || PLACEHOLDER_TOKENS.contains(internalToken)) {
                throw new IllegalStateException("STORAGE_INTERNAL_TOKEN is required to send private attachments");
            }
            return body(storageClient.getPrivateObject(internalToken, tenantId, storageKey, false), storageKey);
        }
        if (privateMode && !isLegacyTemplateKey(tenantId, storageKey)) {
            throw new IllegalArgumentException("Attachment does not belong to this workspace");
        }
        return body(storageClient.downloadFile(storageKey), storageKey);
    }

    static boolean isPrivateKey(String key) {
        return PRIVATE_PREFIXES.stream().anyMatch(key::startsWith);
    }

    static boolean isLegacyTemplateKey(String tenantId, String key) {
        return tenantId != null && tenantId.matches("[A-Za-z0-9_-]{1,64}") && !"v2".equals(tenantId)
                && key.matches("email/templates/" + Pattern.quote(tenantId) + "/[A-Za-z0-9_/-]{1,200}/[^/]+")
                && !key.contains("..");
    }

    private static byte[] body(ResponseEntity<byte[]> response, String storageKey) {
        if (response == null || response.getBody() == null) {
            throw new IllegalStateException("Storage download response is empty: " + storageKey);
        }
        return response.getBody();
    }

    private static String safeMimeType(String mimeType) {
        return mimeType == null || mimeType.isBlank() ? MediaType.APPLICATION_OCTET_STREAM_VALUE : mimeType;
    }
}
