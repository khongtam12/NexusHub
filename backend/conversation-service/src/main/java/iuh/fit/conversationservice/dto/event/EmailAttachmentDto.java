package iuh.fit.conversationservice.dto.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class EmailAttachmentDto {
    private String fileName;
    private String mimeType;
    private long fileSize;
    private String fileUrl;
    private String storageKey;
    private String contentId;
    private String disposition;
    private boolean inline;
}
