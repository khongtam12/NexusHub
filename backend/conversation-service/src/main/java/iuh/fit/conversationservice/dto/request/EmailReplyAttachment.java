package iuh.fit.conversationservice.dto.request;

import lombok.Data;

@Data
public class EmailReplyAttachment {

    private String storageKey;
    private String fileName;
    private String mimeType;
    private long fileSize;
    private String contentId;
    private String disposition;
    private boolean inline;
}
