package iuh.fit.notificationservice.email.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class GmailMessageResponse {
    private String id;
    private String threadId;
    private String snippet;
    private String historyId;
    private String internalDate;
    private Payload payload;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Payload {
        private String mimeType;
        private Body body;
        private List<Header> headers;
        private List<Part> parts;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Header {
        private String name;
        private String value;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Part {
        private String mimeType;
        private String filename;
        private Body body;
        private List<Header> headers;
        private List<Part> parts;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Body {
        private String data;
        private Long size;
        private String attachmentId;
    }
}
