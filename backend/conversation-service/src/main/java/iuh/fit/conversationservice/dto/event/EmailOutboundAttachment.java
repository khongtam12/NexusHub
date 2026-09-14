package iuh.fit.conversationservice.dto.event;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class EmailOutboundAttachment {

    private String storageKey;
    private String fileName;
    private String mimeType;
    private long fileSize;
    private String contentId;
    private String disposition;
    private boolean inline;
}
