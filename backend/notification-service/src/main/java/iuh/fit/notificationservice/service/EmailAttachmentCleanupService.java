package iuh.fit.notificationservice.service;

import iuh.fit.notificationservice.client.StorageClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailAttachmentCleanupService {

    private final StorageClient storageClient;

    public void cleanup(Collection<String> storageKeys) {
        if (storageKeys == null || storageKeys.isEmpty()) {
            return;
        }

        Set<String> failedKeys = new LinkedHashSet<>();
        for (String key : storageKeys) {
            if (key == null || key.isBlank()) {
                continue;
            }

            try {
                storageClient.deleteFile(key);

                log.info(
                        "[EMAIL_CLEANUP] Deleted S3 object key={}",
                        key
                );
            } catch (Exception ex) {
                // Không dừng cleanup các file còn lại.
                log.error(
                        "[EMAIL_CLEANUP] Failed to delete S3 object key={}: {}",
                        key,
                        ex.getMessage(),
                        ex
                );
                failedKeys.add(key);
            }
        }

        if (!failedKeys.isEmpty()) {
            throw new IllegalStateException("Failed to delete S3 objects: " + failedKeys);
        }
    }
}
