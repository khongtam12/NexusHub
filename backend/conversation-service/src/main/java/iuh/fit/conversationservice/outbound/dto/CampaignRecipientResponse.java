package iuh.fit.conversationservice.outbound.dto;

import iuh.fit.conversationservice.outbound.model.RecipientFailureReason;
import iuh.fit.conversationservice.outbound.model.RecipientSkipReason;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CampaignRecipientResponse {
    private String id;
    private String contactId;
    private String contactName;
    private String address;
    private RecipientStatus status;
    private RecipientSkipReason skipReason;
    private RecipientFailureReason failureReason;
    private String conversationId;
    private Instant dispatchedAt;
    private Instant sentAt;
    private Instant repliedAt;
}
