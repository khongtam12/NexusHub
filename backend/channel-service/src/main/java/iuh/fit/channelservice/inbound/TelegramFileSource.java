package iuh.fit.channelservice.inbound;

import iuh.fit.channelservice.client.TelegramApiClient;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.telegram.TelegramFileInfo;
import iuh.fit.channelservice.exception.MediaTooLargeException;
import iuh.fit.channelservice.service.MediaSource;

public class TelegramFileSource implements MediaSource {

    private final TelegramApiClient telegramApiClient;
    private final String botToken;
    private final String fileId;
    private final Long declaredSize;
    private final long telegramMaxBytes;

    public TelegramFileSource(TelegramApiClient telegramApiClient, String botToken, String fileId,
            Long declaredSize, long telegramMaxBytes) {
        this.telegramApiClient = telegramApiClient;
        this.botToken = botToken;
        this.fileId = fileId;
        this.declaredSize = declaredSize;
        this.telegramMaxBytes = telegramMaxBytes;
    }

    @Override
    public MediaContent open(long maxBytes) {
        long limit = Math.min(maxBytes, telegramMaxBytes);
        if (declaredSize != null && declaredSize > limit) {
            throw new MediaTooLargeException(limit);
        }
        TelegramFileInfo info = telegramApiClient.getFile(botToken, fileId);
        return telegramApiClient.downloadFile(botToken, info != null ? info.getFilePath() : null, limit);
    }
}
