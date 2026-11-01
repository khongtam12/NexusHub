package iuh.fit.channelservice.exception;

import lombok.Getter;

@Getter
public class MediaTooLargeException extends MediaTransferException {

    private final long maxBytes;

    public MediaTooLargeException(long maxBytes) {
        super("Media exceeds size limit of " + maxBytes + " bytes", 400);
        this.maxBytes = maxBytes;
    }
}
