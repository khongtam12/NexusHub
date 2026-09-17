package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.request.UpdateAutoReplyEnabledRequest;
import iuh.fit.channelservice.dto.request.UpdateTenantChannelSettingsRequest;
import iuh.fit.channelservice.dto.response.TenantChannelSettingResponse;
import iuh.fit.channelservice.service.TenantChannelSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/channel-settings")
@RequiredArgsConstructor
public class TenantChannelSettingController {

    private final TenantChannelSettingService service;

    @GetMapping("/{tenantId}/{channelType}")
    public TenantChannelSettingResponse getSettings(
            @PathVariable String tenantId,
            @PathVariable String channelType
    ) {
        return service.getSettings(tenantId, channelType);
    }

    @PatchMapping("/{tenantId}/{channelType}")
    public TenantChannelSettingResponse updateSettings(
            @PathVariable String tenantId,
            @PathVariable String channelType,
            @RequestBody UpdateTenantChannelSettingsRequest request
    ) {
        return service.updateSettings(
                tenantId,
                channelType,
                request.getSettings()
        );
    }

    @PatchMapping("/{tenantId}/{channelType}/auto-reply")
    public TenantChannelSettingResponse updateAutoReplyEnabled(
            @PathVariable String tenantId,
            @PathVariable String channelType,
            @RequestBody UpdateAutoReplyEnabledRequest request
    ) {
        return service.updateAutoReplyEnabled(
                tenantId,
                channelType,
                Boolean.TRUE.equals(request.getEnabled())
        );
    }

    @GetMapping("/{tenantId}/{channelType}/auto-reply/enabled")
    public Boolean isAutoReplyEnabled(
            @PathVariable String tenantId,
            @PathVariable String channelType
    ) {
        return service.isAutoReplyEnabled(tenantId, channelType);
    }
}
