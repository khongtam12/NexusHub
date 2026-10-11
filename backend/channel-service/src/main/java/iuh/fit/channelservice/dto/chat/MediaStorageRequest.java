package iuh.fit.channelservice.dto.chat;

public record MediaStorageRequest(String platformKey, String tenantId, String channelId, String keyHint,
        String fileName, String fallbackMimeType) {
}
