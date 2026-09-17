package iuh.fit.channelservice.mapper;

import iuh.fit.channelservice.dto.response.TenantChannelSettingResponse;
import org.mapstruct.Mapper;
import  iuh.fit.channelservice.entity.TenantChannelSetting;

@Mapper(componentModel = "spring")
public interface TenantChannelSettingMapper {
    TenantChannelSettingResponse toResponse(TenantChannelSetting setting);
}
