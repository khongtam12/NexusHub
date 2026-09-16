package iuh.fit.notificationservice.email.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class GmailHistoryResponse {
    private List<GmailHistoryRecord> history;
    private String nextPageToken;
    private String historyId;
}
