package iuh.fit.identityservice.dto.response;

import java.util.List;

public record AdminUserDetailResponse(
        AdminUserResponse user,
        List<TenantMembershipResponse> memberships,
        /** true khi không gọi được membership-service; phần memberships khi đó rỗng. */
        boolean membershipsUnavailable) {
}
