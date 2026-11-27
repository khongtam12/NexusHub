package iuh.fit.membershipservice.dto.request;

import iuh.fit.membershipservice.model.MembershipStatus;
import lombok.Data;

@Data
public class QuickUpdateTeammateRequest {
    private MembershipStatus status;
    private String copilotAccess;
}

