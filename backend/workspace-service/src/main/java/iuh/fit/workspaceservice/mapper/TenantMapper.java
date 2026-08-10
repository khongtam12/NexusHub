package iuh.fit.workspaceservice.mapper;

import iuh.fit.workspaceservice.dto.WorkspaceConfigDto;
import iuh.fit.workspaceservice.dto.response.TenantResponse;
import iuh.fit.workspaceservice.model.Tenant;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TenantMapper {
    TenantResponse toTenantResponse(Tenant tenant);

    WorkspaceConfigDto toWorkspaceConfigDto(Tenant tenant);
}
