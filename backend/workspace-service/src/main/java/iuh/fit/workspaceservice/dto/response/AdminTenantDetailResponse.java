package iuh.fit.workspaceservice.dto.response;

import java.util.List;

public record AdminTenantDetailResponse(
        AdminTenantResponse tenant,
        List<AdminTenantMemberResponse> members,
        AdminTenantMemberResponse owner,
        /** true khi không gọi được membership-service; members/owner khi đó rỗng. */
        boolean membersUnavailable) {
}
