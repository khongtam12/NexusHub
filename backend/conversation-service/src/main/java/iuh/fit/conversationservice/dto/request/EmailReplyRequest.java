package iuh.fit.conversationservice.dto.request;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class EmailReplyRequest {
    @NotEmpty
    private List<String> to;
    private List<String> cc;
    private List<String> bcc;
    private String subject;

    private String textBody;
    private String htmlBody;

    private String inReplyTo;
    private String references;
    private String replyToMessageId;
    private String senderId;

    private List<EmailReplyAttachment> attachments;
}
