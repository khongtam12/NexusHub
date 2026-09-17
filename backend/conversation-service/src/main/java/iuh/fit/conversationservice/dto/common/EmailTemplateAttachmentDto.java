package iuh.fit.conversationservice.dto.common;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailTemplateAttachmentDto {
    private String id;
    private String fileName;
    private String mimeType;
    private Long fileSize;
    private String storageKey;
    private String fileUrl;
    private Boolean inline;
    private String contentId;
}
