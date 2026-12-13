package iuh.fit.channelservice.exception;

/** No provider upload has been attempted for this attachment. */
public class KnowledgeMediaDownloadException extends MediaTransferException {
    public KnowledgeMediaDownloadException(String message, int errorCode) {
        super(message, errorCode);
    }
}
