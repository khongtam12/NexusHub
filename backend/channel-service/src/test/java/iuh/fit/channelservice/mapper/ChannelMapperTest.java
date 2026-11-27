package iuh.fit.channelservice.mapper;

import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.policy.ChannelConfigPolicies;
import iuh.fit.channelservice.policy.TelegramConfigPolicy;
import iuh.fit.channelservice.service.TelegramService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * config JSONB được trả thẳng cho frontend, mà bot token của Telegram nằm chung
 * trong đó - nên mapper là chốt chặn cuối cùng trước khi secret ra khỏi service.
 */
@ExtendWith(MockitoExtension.class)
class ChannelMapperTest {

    @Mock
    private WorkspaceClient workspaceClient;
    @Mock
    private StringRedisTemplate redisTemplate;
    @Spy
    private ChannelConfigPolicies configPolicies = new ChannelConfigPolicies(List.of(new TelegramConfigPolicy()));

    @InjectMocks
    private ChannelMapper channelMapper;

    @Test
    void khongTraBotTokenVaWebhookSecretRaNgoai() {
        Map<String, Object> config = new HashMap<>();
        config.put(TelegramService.CONFIG_BOT_TOKEN, "123456:AAEsecretTokenXyzw");
        config.put(TelegramService.CONFIG_WEBHOOK_SECRET, "super-secret-value");
        config.put(TelegramService.CONFIG_BOT_USERNAME, "nexus_support_bot");
        config.put(TelegramService.CONFIG_LAST_INBOUND_ERROR, "conversation-service không phản hồi");

        ChannelResponse response = channelMapper.toChannelResponse(TenantChannel.builder()
                .id("channel-1")
                .tenantId("tenant-1")
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot hỗ trợ")
                .config(config)
                .isActive(true)
                .build());

        assertThat(response.getConfig().get(TelegramService.CONFIG_BOT_TOKEN)).isEqualTo("****Xyzw");
        assertThat(response.getConfig()).doesNotContainKey(TelegramService.CONFIG_WEBHOOK_SECRET);
        // Thông tin không nhạy cảm vẫn giữ nguyên để UI hiển thị.
        assertThat(response.getConfig().get(TelegramService.CONFIG_BOT_USERNAME)).isEqualTo("nexus_support_bot");
        // Trạng thái lỗi được giữ nhưng không lộ chẩn đoán nội bộ.
        assertThat(response.getConfig().get(TelegramService.CONFIG_LAST_INBOUND_ERROR))
                .isEqualTo("The channel could not process an incoming message. Please check the connection or contact support.");
        // Không được sửa đổi config gốc của entity.
        assertThat(config.get(TelegramService.CONFIG_BOT_TOKEN)).isEqualTo("123456:AAEsecretTokenXyzw");
    }

    @Test
    void kenhNgoaiWidgetKhongSinhSnippetVaKhongGoiWorkspaceHayRedis() {
        ChannelResponse response = channelMapper.toChannelResponse(TenantChannel.builder()
                .id("channel-1")
                .tenantId("tenant-1")
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot hỗ trợ")
                .config(Map.of())
                .isActive(true)
                .build());

        assertThat(response.getEmbedScriptSnippet()).isNull();
        verifyNoInteractions(workspaceClient, redisTemplate);
    }
}
