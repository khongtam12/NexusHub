package iuh.fit.notificationservice.email.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class SendTestEmailRequest {

    @NotBlank
    private String mailboxConnectionId;

    @NotBlank
    private String tenantId;

    @NotEmpty
    private List<String> to;

    @NotBlank
    private String subject;

    private String textBody;
    private String htmlBody;
}
