package iuh.fit.notificationservice.email.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class SendEmailResult {

    private boolean success;
    private String providerMessageId;
    private String errorMessage;

    public static SendEmailResult success(
            String providerMessageId
    ) {
        return SendEmailResult.builder()
                .success(true)
                .providerMessageId(providerMessageId)
                .build();
    }

    public static SendEmailResult failed(
            String message
    ) {
        return SendEmailResult.builder()
                .success(false)
                .errorMessage(message)
                .build();
    }
}
