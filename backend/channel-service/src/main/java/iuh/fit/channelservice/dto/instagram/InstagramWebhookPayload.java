package iuh.fit.channelservice.dto.instagram;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class InstagramWebhookPayload {
    private String object;
    private List<Entry> entry;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Entry {
        private String id;
        private Long time;
        private List<Messaging> messaging;
        private List<Change> changes;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Change {
        private String field;
        private Messaging value;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Messaging {
        private Participant sender;
        private Participant recipient;
        private Long timestamp;
        private Message message;
        private Reaction reaction;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Reaction {
        private String mid;
        private String action;
        private String reaction;
        private String emoji;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Participant {
        private String id;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Message {
        private String mid;
        private String text;

        @JsonProperty("is_echo")
        private Boolean isEcho;

        @JsonProperty("is_deleted")
        private Boolean isDeleted;

        @JsonProperty("reply_to")
        private ReplyTo replyTo;

        private List<Attachment> attachments;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ReplyTo {
        private String mid;
        private Story story;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Story {
        private String id;
        private String url;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Attachment {
        private String type;
        private AttachmentPayload payload;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AttachmentPayload {
        private String url;
        private String title;

        @JsonProperty("sticker_id")
        private String stickerId;
    }
}

