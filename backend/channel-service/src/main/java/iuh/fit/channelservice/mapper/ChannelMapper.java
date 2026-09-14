package iuh.fit.channelservice.mapper;

import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.model.TenantChannel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class ChannelMapper {
    @Value("${SCRIPT_EMBEDING:http://192.168.100.187:8080/widget.js}")
    private String script;

    private final WorkspaceClient workspaceClient;
    private final StringRedisTemplate redisTemplate;

    public ChannelResponse toChannelResponse(TenantChannel tenantChannel) {
        String appId = tenantChannel.getTenantId();

        String appIdKey = "ws:appid:" + tenantChannel.getTenantId();
        String configKey = "ws:config:" + tenantChannel.getTenantId();

        try {
            String cachedAppId = redisTemplate.opsForValue().get(appIdKey);
            if (cachedAppId != null && !cachedAppId.isBlank()) {
                log.info("⚡ [channel-service Redis HIT ws:appid] tenantId={} -> appId={}", tenantChannel.getTenantId(), cachedAppId);
                appId = cachedAppId;
            } else {
                String configJson = redisTemplate.opsForValue().get(configKey);
                if (configJson != null && configJson.contains("\"appId\":\"")) {
                    int start = configJson.indexOf("\"appId\":\"") + 9;
                    int end = configJson.indexOf("\"", start);
                    if (start > 8 && end > start) {
                        String extractedAppId = configJson.substring(start, end);
                        if (!extractedAppId.isBlank()) {
                            log.info("⚡ [channel-service Redis HIT ws:config] tenantId={} -> appId={}", tenantChannel.getTenantId(), extractedAppId);
                            appId = extractedAppId;
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Redis read error in channel-service: {}", e.getMessage());
        }

        if (appId.equals(tenantChannel.getTenantId())) {
            try {
                String fetchedAppId = workspaceClient.getAppIdByTenantId(tenantChannel.getTenantId());
                if (fetchedAppId != null && !fetchedAppId.isBlank()) {
                    appId = fetchedAppId;
                }
            } catch (Exception ignored) {
            }
        }

        String snippet = String.format("<script src=\"%s\" data-app-id=\"%s\" data-channel-id=\"%s\"></script>", script,
                appId, tenantChannel.getId());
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

    public EmailChannelVerificationResponse toChannelEmailResponse(TenantChannel tenantChannel) {
        return EmailChannelVerificationResponse.builder()
                .channelId(tenantChannel.getId())
                .tenantId(tenantChannel.getTenantId())
                .channelType(tenantChannel.getChannelType())
                .displayName(tenantChannel.getDisplayName())
                .config(tenantChannel.getConfig())
                .isActive(tenantChannel.isActive())
                .build();
    }
}
