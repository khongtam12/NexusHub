package iuh.fit.membershipservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BulkInvitationResponse {
    private int sentCount;
    private List<String> skippedDuplicates;
    private List<RowError> errors;
    private List<SentInvite> sentInvites;

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class RowError {
        private int row;
        private String email;
        private String reason;
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class SentInvite {
        private String email;
        private String inviteLink;
    }
}

