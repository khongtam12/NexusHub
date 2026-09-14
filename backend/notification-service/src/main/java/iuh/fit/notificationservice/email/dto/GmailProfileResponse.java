package iuh.fit.notificationservice.email.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class GmailProfileResponse {

    @JsonProperty("emailAddress")
    private String emailAddress;

    @JsonProperty("historyId")
    private Long historyId;

    @JsonProperty("messagesTotal")
    private Long messagesTotal;

    @JsonProperty("threadsTotal")
    private Long threadsTotal;
}
