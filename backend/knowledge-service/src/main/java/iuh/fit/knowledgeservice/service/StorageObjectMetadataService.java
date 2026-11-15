package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.response.StorageObjectMetadataResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StorageObjectMetadataService {
    private final StorageServiceClient storageClient;
    private final String internalToken;

    public StorageObjectMetadataService(StorageServiceClient storageClient,
            @Value("${storage.internal-token:}") String internalToken) {
        this.storageClient = storageClient;
        this.internalToken = internalToken;
    }

    public StorageObjectMetadataResponse requireMetadata(String key) {
        if (internalToken == null || internalToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "STORAGE_METADATA_UNAVAILABLE: STORAGE_INTERNAL_TOKEN is not configured");
        }
        return storageClient.getMetadata(internalToken, key);
    }
}
