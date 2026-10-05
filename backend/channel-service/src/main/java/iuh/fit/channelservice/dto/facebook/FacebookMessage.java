package iuh.fit.channelservice.dto.facebook;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class FacebookMessage {
    private String mid;
    private String text;
    @JsonProperty("is_echo")
    private Boolean isEcho;
    @JsonProperty("reply_to")
    private FacebookReplyTo replyTo;
    private List<FacebookAttachment> attachments;
}
