package iuh.fit.notificationservice.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "gmail_message_dedup")
public class GmailMessageDedup {
    @Id
    private String id;

    private String tenantId;
    private String mailboxEmail;
    private String messageId;
    private String threadId;
    private LocalDateTime createdAt;
}
