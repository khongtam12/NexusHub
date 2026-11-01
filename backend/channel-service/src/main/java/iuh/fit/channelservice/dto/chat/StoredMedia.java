package iuh.fit.channelservice.dto.chat;

public record StoredMedia(String fileUrl, String storageKey, String mimeType, long size) {
}
