package iuh.fit.channelservice.dto.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class MessageAttachmentEvent {
    public record KnowledgeMediaRef(String messageId, String assetId) {}

    @JsonIgnore
    private KnowledgeMediaRef knowledgeMediaRef;

    private String id;

    @JsonProperty("storage_key")
    private String storageKey;

    @JsonProperty("file_name")
    private String fileName;

    @JsonProperty("file_size_byte")
    private Long fileSizeByte;

    @JsonProperty("mime_type")
    private String mimeType;

    @JsonProperty("file_url")
    private String fileUrl;

    @JsonProperty("content_id")
    private String contentId;

    private String disposition;
    private Boolean inline;
}
