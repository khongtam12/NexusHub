package iuh.fit.channelservice.dto.zalobot;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ZaloBotMessage {

    @JsonProperty("message_id")
    private String messageId;

    private Long date;

    @JsonProperty("message_type")
    private String messageType;

    private ZaloBotUser from;

    private ZaloBotChat chat;

    private String text;

    @JsonProperty("photo_url")
    private String photoUrl;

    private String caption;

    private String sticker;

    @JsonProperty("sticker_url")
    private String stickerUrl;

    private String url;

    @JsonProperty("voice_url")
    private String voiceUrl;

    @JsonProperty("file_url")
    private String fileUrl;

    @JsonProperty("file_name")
    private String fileName;

    @JsonProperty("file_size")
    private Long fileSize;

    @JsonProperty("link_url")
    private String linkUrl;

    private String title;

    private String description;

    @JsonProperty("thumbnail_url")
    private String thumbnailUrl;
}
