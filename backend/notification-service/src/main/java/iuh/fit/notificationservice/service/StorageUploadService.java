package iuh.fit.notificationservice.service;

import iuh.fit.notificationservice.client.StorageClient;
import iuh.fit.notificationservice.dto.StorageUploadResponse;
import iuh.fit.notificationservice.dto.StorageUploadResult;
import iuh.fit.notificationservice.util.ByteArrayMultipartFile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
@Slf4j
@RequiredArgsConstructor
public class StorageUploadService {

    private final StorageClient storageClient;

    public StorageUploadResult upload(byte[] content, String fileName, String mimeType, String folder) {
        String safeMimeType = (mimeType == null || mimeType.isBlank())
                ? MediaType.APPLICATION_OCTET_STREAM_VALUE
                : mimeType;

        MultipartFile multipartFile = new ByteArrayMultipartFile(
                content,
                "file",
                fileName,
                safeMimeType
        );

        StorageUploadResponse response = storageClient.uploadFile(multipartFile, folder);
        if (response == null || response.getData() == null) {
            throw new IllegalStateException("Storage upload response missing data");
        }

        StorageUploadResult result = response.getData();
        log.info("[StorageUploadService] Uploaded file={}, url={}", result.getFileName(), result.getUrl());
        return result;
    }


    public byte[] download(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new IllegalArgumentException(
                    "Attachment storageKey is required"
            );
        }

        ResponseEntity<byte[]> response =
                storageClient.downloadFile(storageKey);

        if (response == null || response.getBody() == null) {
            throw new IllegalStateException(
                    "Storage download response is empty: " + storageKey
            );
        }

        return response.getBody();
    }
}
