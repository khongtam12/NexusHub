package iuh.fit.channelservice.service;

import iuh.fit.channelservice.dto.response.TenantChannelSettingResponse;
import iuh.fit.channelservice.model.TenantChannelSetting;
import iuh.fit.channelservice.mapper.TenantChannelSettingMapper;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.repository.TenantChannelSettingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class TenantChannelSettingService {
    public static final String REPLY_CLOSED_POLICY = "replyClosedConversationPolicy";
    public static final String CONVERT_TO_TICKETS = "convertToTickets";
    public static final String DEFAULT_TICKET_TYPE = "defaultTicketType";
    public static final String SPLIT_ON_SUBJECT_CHANGE = "splitConversationsOnSubjectChange";

    private static final List<String> EMAIL_INBOUND_KEYS = List.of(
            CONVERT_TO_TICKETS,
            DEFAULT_TICKET_TYPE,
            REPLY_CLOSED_POLICY,
            SPLIT_ON_SUBJECT_CHANGE);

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

    @Transactional(readOnly = true)
    public Map<String, Object> emailInboundSettings(String tenantId) {
        Map<String, Object> stored = repository
                .findByTenantIdAndChannelType(tenantId, ChannelType.EMAIL)
                .map(TenantChannelSetting::getSettings)
                .orElse(Map.of());

        Map<String, Object> result = new HashMap<>();
        for (String key : EMAIL_INBOUND_KEYS) {
            Object value = stored.get(key);
            if (value != null) {
                result.put(key, value);
            }
        }
        return result;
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
                    REPLY_CLOSED_POLICY, "REOPEN",
                    SPLIT_ON_SUBJECT_CHANGE, false
            );
        }

        return Map.of();
    }

    private ChannelType parseChannelType(String channelType) {
        return ChannelType.valueOf(channelType.trim().toUpperCase());
    }


}
