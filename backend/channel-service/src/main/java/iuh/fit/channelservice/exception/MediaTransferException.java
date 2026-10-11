package iuh.fit.channelservice.exception;

public class MediaTransferException extends ChannelApiException {

    public MediaTransferException(String message, Integer errorCode) {
        super(message, errorCode, null);
    }

    public MediaTransferException(String message, Throwable cause) {
        super(message, cause);
    }
}
