package iuh.fit.channelservice.mapper;

import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.model.TenantChannel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ChannelMapper {
    @Value("${SCRIPT_EMBEDING}")
    private  String script;
    public  ChannelResponse toChannelResponse(TenantChannel tenantChannel) {
        String snippet = String.format("<script src=\"%s\" data-channel-id=\"%s\"></script>", script, tenantChannel.getId());
        return ChannelResponse.builder()
                .id(tenantChannel.getId())
                .tenantId(tenantChannel.getTenantId())
                .channelType(tenantChannel.getChannelType())
                .displayName(tenantChannel.getDisplayName())
                .config(tenantChannel.getConfig())
                .isActive(tenantChannel.isActive())
                .embedScriptSnippet(snippet)
                .build();
    }
}
