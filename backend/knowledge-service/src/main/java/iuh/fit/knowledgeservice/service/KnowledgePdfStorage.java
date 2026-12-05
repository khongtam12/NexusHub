package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.response.KnowledgePdfReadResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;

@Service
public class KnowledgePdfStorage {
    private static final String FILE_NAME = "[A-Za-z0-9_-][A-Za-z0-9_.-]{0,199}";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final StorageServiceClient client;
    private final String token;

    public KnowledgePdfStorage(StorageServiceClient client,
            @Value("${storage.internal-token:}") String token) {
        this.client = client;
        this.token = token;
    }

    public String requireOwnedKey(String tenantId, String config) {
        final String key;
        try {
            key = JSON.readTree(config).path("storageKey").asText("");
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid PDF storage reference", e);
        }
        if (tenantId != null && tenantId.matches("[A-Za-z0-9_-]{1,64}")
                && key.matches("knowledges/pdf/" + tenantId + "/" + FILE_NAME)) {
            return key;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PDF storage key is not owned by this workspace");
    }

    public byte[] read(String tenantId, String config) {
        String key = requireOwnedKey(tenantId, config);
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "PDF storage authentication is not configured");
        }
        final byte[] bytes;
        try {
            bytes = client.downloadKnowledgePdf(token, key);
        } catch (FeignException e) {
            HttpStatus status = switch (e.status()) {
                case 404 -> HttpStatus.NOT_FOUND;
                case 413 -> HttpStatus.PAYLOAD_TOO_LARGE;
                default -> HttpStatus.BAD_GATEWAY;
            };
            // Do not propagate Feign's request details (they are not needed for source history).
            throw new ResponseStatusException(status, "Could not read PDF from storage (HTTP " + e.status() + ")");
        }
        if (bytes == null || !new String(bytes, 0, Math.min(bytes.length, 1024), StandardCharsets.US_ASCII)
                .contains("%PDF-")) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Stored file is not a PDF");
        }
        return bytes;
    }

    public KnowledgePdfReadResponse createReadUrl(String tenantId, String config) {
        return createReadUrl(tenantId, config, null, null);
    }

    /**
     * @param disposition {@code inline} (default when {@code null}) or {@code attachment}
     * @param fileName    name offered to the browser, or {@code null}
     */
    public KnowledgePdfReadResponse createReadUrl(String tenantId, String config, String disposition,
            String fileName) {
        String key = requireOwnedKey(tenantId, config);
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "PDF storage authentication is not configured");
        }
        try {
            return client.createKnowledgePdfRead(token, new StorageServiceClient.KnowledgePdfReadRequest(
                    tenantId, key, disposition, fileName));
        } catch (FeignException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not prepare PDF preview");
        }
    }
}
