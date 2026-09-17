package iuh.fit.channelservice.service;

import iuh.fit.channelservice.dto.response.TenantChannelSettingResponse;
import iuh.fit.channelservice.entity.TenantChannelSetting;
import iuh.fit.channelservice.mapper.TenantChannelSettingMapper;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.repository.TenantChannelSettingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class TenantChannelSettingService {
    private final TenantChannelSettingMapper tenantChannelSettingMapper;

    private final TenantChannelSettingRepository repository;

    @Transactional(readOnly = true)
    public TenantChannelSettingResponse getSettings(String tenantId, String channelType) {
        ChannelType parsedChannelType = parseChannelType(channelType);
        TenantChannelSetting setting = repository
                .findByTenantIdAndChannelType(tenantId, parsedChannelType)
                .orElseGet(() -> buildDefaultSetting(tenantId, parsedChannelType));

        return tenantChannelSettingMapper.toResponse(setting);
    }

    @Transactional
    public TenantChannelSettingResponse updateSettings(
            String tenantId,
            String channelType,
            Map<String, Object> patch
    ) {
        ChannelType parsedChannelType = parseChannelType(channelType);
        TenantChannelSetting setting = repository
                .findByTenantIdAndChannelType(tenantId, parsedChannelType)
                .orElseGet(() -> buildDefaultSetting(tenantId, parsedChannelType));

        Map<String, Object> merged = new HashMap<>(setting.getSettings());
        if (patch != null) {
            merged.putAll(patch);
        }

        setting.setSettings(merged);
        TenantChannelSetting saved = repository.save(setting);
        return tenantChannelSettingMapper.toResponse(saved);
    }

    @Transactional
    public TenantChannelSettingResponse updateAutoReplyEnabled(
            String tenantId,
            String channelType,
            boolean enabled
    ) {
        return updateSettings(
                tenantId,
                channelType,
                Map.of("autoReplyEnabled", enabled)
        );
    }

    @Transactional(readOnly = true)
    public boolean isAutoReplyEnabled(String tenantId, String channelType) {
        ChannelType parsedChannelType = parseChannelType(channelType);
        return repository
                .findByTenantIdAndChannelType(tenantId, parsedChannelType)
                .map(setting -> Boolean.TRUE.equals(
                        setting.getSettings().get("autoReplyEnabled")
                ))
                .orElse(false);
    }

    private TenantChannelSetting buildDefaultSetting(String tenantId, ChannelType channelType) {
        return TenantChannelSetting.builder()
                .tenantId(tenantId)
                .channelType(channelType)
                .settings(defaultSettings(channelType))
                .build();
    }

    private Map<String, Object> defaultSettings(ChannelType channelType) {
        if (channelType == ChannelType.EMAIL) {
            return Map.of(
                    "autoReplyEnabled", false,
                    "markAutoresponderAsSpam", true,
                    "replyClosedConversationPolicy", "KEEP_CLOSED"
            );
        }

        return Map.of();
    }

    private ChannelType parseChannelType(String channelType) {
        return ChannelType.valueOf(channelType.trim().toUpperCase());
    }


}
