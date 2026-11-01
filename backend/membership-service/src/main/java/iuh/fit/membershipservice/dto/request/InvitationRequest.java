package iuh.fit.membershipservice.dto.request;

import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.SeatType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class InvitationRequest {
    private String tenantId;
    private String invitedBy;
    private String email; // Single email (backward compatibility)
    private List<String> emails; // Batch emails list
    private String primaryInbox;
    private String secondaryInbox;
    private String nameInvited;
    private MembershipRole role;
    private SeatType seatType;
    private String customRoleId;
    private Map<String, Object> customPermissions;
    /**
     * Must be explicitly true when customPermissions are a per-member override.
     * Normal role assignment resolves permissions from the referenced role.
     */
    private Boolean overrideRolePermissions;
}
