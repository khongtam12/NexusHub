package iuh.fit.conversationservice.outbound.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UnsubscribeInfoResponse {
    private String maskedEmail;
    private boolean unsubscribed;
}
