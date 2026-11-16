package iuh.fit.channelservice.mapper;

import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.policy.ChannelConfigPolicies;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class ChannelMapper {

    public static final String MASK = "****";

    @Value("${widget.script-url}")
    private String script;

    @Value("${widget.api-base-url:}")
    private String widgetApiBaseUrl;

    private final WorkspaceClient workspaceClient;
    private final StringRedisTemplate redisTemplate;
    private final ChannelConfigPolicies configPolicies;

    public ChannelResponse toChannelResponse(TenantChannel tenantChannel) {
        // Snippet nhúng chỉ có nghĩa với Web Widget; kênh khác không cần tra appId
        // (đỡ một lượt Redis + một lượt gọi workspace-service cho mỗi kênh).
        if (tenantChannel.getChannelType() != ChannelType.WEB_WIDGET) {
            return ChannelResponse.builder()
                    .id(tenantChannel.getId())
                    .tenantId(tenantChannel.getTenantId())
                    .channelType(tenantChannel.getChannelType())
                    .displayName(tenantChannel.getDisplayName())
                    .config(maskSecrets(tenantChannel.getConfig()))
                    .isActive(tenantChannel.isActive())
                    .brandId(tenantChannel.getBrandId())
                    .build();
        }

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

        String apiBaseAttribute = widgetApiBaseUrl == null || widgetApiBaseUrl.isBlank()
                ? ""
                : String.format(" data-api-base-url=\"%s\"", widgetApiBaseUrl);
        String snippet = String.format(
                "<script src=\"%s\" data-app-id=\"%s\" data-channel-id=\"%s\"%s></script>",
                script, appId, tenantChannel.getId(), apiBaseAttribute);
        return ChannelResponse.builder()
                .id(tenantChannel.getId())
                .tenantId(tenantChannel.getTenantId())
                .channelType(tenantChannel.getChannelType())
                .displayName(tenantChannel.getDisplayName())
                .config(maskSecrets(tenantChannel.getConfig()))
                .isActive(tenantChannel.isActive())
                .brandId(tenantChannel.getBrandId())
                .embedScriptSnippet(snippet)
                .build();
    }

    /**
     * Thay giá trị của các khoá bí mật bằng chuỗi đã che. Bot token của Telegram
     * nằm chung trong config JSONB với các tuỳ chọn hiển thị, mà cả config được
     * trả thẳng cho frontend, nên phải lọc ở đây trước khi ra khỏi service.
     */
    private Map<String, Object> maskSecrets(Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return config;
        }
        Map<String, Object> masked = new HashMap<>(config);
        masked.keySet().removeAll(configPolicies.hiddenKeys());
        Object inboundError = masked.get("lastInboundError");
        if (inboundError != null && !String.valueOf(inboundError).isBlank()) {
            masked.put("lastInboundError", "The channel could not process an incoming message. Please check the connection or contact support.");
        }
        for (String key : configPolicies.secretKeys()) {
            Object value = masked.get(key);
            if (value != null) {
                masked.put(key, mask(String.valueOf(value)));
            }
        }
        return masked;
    }

    /** Giữ lại 4 ký tự cuối để người dùng nhận ra mình đã dán token nào. */
    private String mask(String secret) {
        if (secret.length() <= 4) {
            return MASK;
        }
        return MASK + secret.substring(secret.length() - 4);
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
