package iuh.fit.workspaceservice.dto.response;

import java.util.List;

public record AdminTenantDetailResponse(
        AdminTenantResponse tenant,
        List<AdminTenantMemberResponse> members,
        AdminTenantMemberResponse owner,
        boolean membersUnavailable) {
}
