package iuh.fit.membershipservice.mapper;

import iuh.fit.membershipservice.dto.response.TenantInvitationResponse;
import iuh.fit.membershipservice.model.TenantInvitation;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface TenantInvitationMapper {

    @Mapping(target = "customRoleId", source = "customRole.id")
    @Mapping(target = "customRoleName", source = "customRole.name")
    TenantInvitationResponse toTenantInvitationResponse(TenantInvitation tenantInvitation);
}
