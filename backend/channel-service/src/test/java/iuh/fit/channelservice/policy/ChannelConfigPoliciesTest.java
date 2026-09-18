package iuh.fit.channelservice.policy;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.service.TelegramService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChannelConfigPoliciesTest {

    private record FakePolicy(ChannelType type, Set<String> secretKeys, Set<String> systemOnlyKeys,
            Set<String> hiddenKeys) implements ChannelConfigPolicy {
    }

    @Test
    void gopKhoaCuaMoiKenh() {
        ChannelConfigPolicies policies = new ChannelConfigPolicies(List.of(
                new TelegramConfigPolicy(),
                new FakePolicy(ChannelType.FB_MESSENGER, Set.of("pageAccessToken"), Set.of("pageName"),
                        Set.of("appSecret"))));

        assertThat(policies.secretKeys()).containsExactlyInAnyOrder(
                TelegramService.CONFIG_BOT_TOKEN, TelegramService.CONFIG_WEBHOOK_SECRET, "pageAccessToken");
        assertThat(policies.systemOnlyKeys()).contains(TelegramService.CONFIG_WEBHOOK_SECRET, "pageName");
        assertThat(policies.hiddenKeys()).containsExactlyInAnyOrder(TelegramService.CONFIG_WEBHOOK_SECRET, "appSecret",
                ChannelConfigPolicies.IDENTITY_FINGERPRINT);
    }

    @Test
    void khongCoPolicyNao_thiVanChanVaGiauDauVanTayDanhTinh() {
        ChannelConfigPolicies policies = new ChannelConfigPolicies(List.of());

        assertThat(policies.secretKeys()).isEmpty();
        assertThat(policies.systemOnlyKeys()).containsExactly(ChannelConfigPolicies.IDENTITY_FINGERPRINT);
        assertThat(policies.hiddenKeys()).containsExactly(ChannelConfigPolicies.IDENTITY_FINGERPRINT);
    }

    /** Unique index so sánh giá trị thô trong JSONB, mã hoá (có IV ngẫu nhiên) là index vô dụng. */
    @Test
    void dauVanTayDanhTinhKhongPhaiKhoaBiMat() {
        ChannelConfigPolicies policies = new ChannelConfigPolicies(List.of(new TelegramConfigPolicy()));

        assertThat(policies.secretKeys()).doesNotContain(ChannelConfigPolicies.IDENTITY_FINGERPRINT);
    }

    @Test
    void haiPolicyChoCungMotKenh_thiTuChoiKhoiDong() {
        assertThatThrownBy(() -> new ChannelConfigPolicies(List.of(
                new TelegramConfigPolicy(), new TelegramConfigPolicy())))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void telegramGiuNguyenBoKhoaDaCo() {
        TelegramConfigPolicy telegram = new TelegramConfigPolicy();

        assertThat(telegram.secretKeys()).containsExactlyInAnyOrder("botToken", "webhookSecret");
        assertThat(telegram.systemOnlyKeys()).containsExactlyInAnyOrder(
                "webhookSecret", "botUsername", "webhookRegisteredAt", "lastInboundError", "lastInboundErrorAt");
        assertThat(telegram.hiddenKeys()).containsExactly("webhookSecret");
    }
}
