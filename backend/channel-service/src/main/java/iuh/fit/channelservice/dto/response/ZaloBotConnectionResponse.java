package iuh.fit.channelservice.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ZaloBotConnectionResponse {

    private String channelId;

    private String botName;

    private String botId;

    private String accountType;

    private boolean connected;

    private String webhookUrl;

    private String expectedWebhookUrl;

    private Boolean verificationOk;

    private String verificationOutcome;

    private String verificationHint;

    private String lastInboundErrorMessage;

    private Long lastInboundErrorAt;

    private String message;

    public String getLastInboundErrorMessage() {
        return lastInboundErrorMessage == null || lastInboundErrorMessage.isBlank() ? null
                : "The channel could not process an incoming message. Please check the connection or contact support.";
    }
}
