package iuh.fit.membershipservice.dto.request;

import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.SeatType;
import lombok.Data;

import java.util.Map;

@Data
public class UpdateMemberPermissionsRequest {
    private MembershipRole role;
    private String customRoleId;
    private SeatType seatType;
    private Map<String, Object> customPermissions;
    private Boolean clearCustomPermissions;
}
