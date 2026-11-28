package iuh.fit.membershipservice.dto.request;

import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.SeatType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BulkInvitationRequest {
    private String tenantId;
    private List<BulkInvitationItem> items;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BulkInvitationItem {
        private String email;
        private String name;
        private MembershipRole role;
        private String customRoleId;
        private SeatType seatType;
        private String primaryInbox;
    }
}

