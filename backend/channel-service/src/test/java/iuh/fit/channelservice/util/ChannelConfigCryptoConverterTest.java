package iuh.fit.channelservice.util;

import iuh.fit.channelservice.policy.ChannelConfigPolicies;
import iuh.fit.channelservice.policy.TelegramConfigPolicy;
import iuh.fit.channelservice.service.TelegramService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ChannelConfigCryptoConverterTest {

    private static final String KEY = Base64.getEncoder()
            .encodeToString("test-only-key-32-bytes-!!-123456".getBytes());
    private static final String TOKEN = "123456789:AAF-fake-bot-token";
    private static final String SECRET = "webhook-secret-abc";

    private SecretCipher cipher;
    private ChannelConfigCryptoConverter converter;

    @BeforeEach
    void setUp() {
        cipher = new SecretCipher(KEY);
        cipher.initKey();
        converter = new ChannelConfigCryptoConverter(cipher,
                new ChannelConfigPolicies(List.of(new TelegramConfigPolicy())));
    }

    private Map<String, Object> config() {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put(TelegramService.CONFIG_BOT_TOKEN, TOKEN);
        config.put(TelegramService.CONFIG_WEBHOOK_SECRET, SECRET);
        config.put(TelegramService.CONFIG_BOT_USERNAME, "nexus_bot");
        config.put("targetInboxId", "inbox-1");
        return config;
    }

    @Test
    void maHoaDungNhungKhoaBiMat_giuNguyenPhanConLai() {
        Map<String, Object> stored = converter.convertToDatabaseColumn(config());

        assertThat(cipher.isEncrypted((String) stored.get(TelegramService.CONFIG_BOT_TOKEN))).isTrue();
        assertThat(cipher.isEncrypted((String) stored.get(TelegramService.CONFIG_WEBHOOK_SECRET))).isTrue();
        assertThat(stored.get(TelegramService.CONFIG_BOT_USERNAME)).isEqualTo("nexus_bot");
        assertThat(stored.get("targetInboxId")).isEqualTo("inbox-1");
    }

    @Test
    void diQuaCaHaiChieuThiRaDungGiaTriBanDau() {
        Map<String, Object> stored = converter.convertToDatabaseColumn(config());

        Map<String, Object> loaded = converter.convertToEntityAttribute(stored);

        assertThat(loaded).isEqualTo(config());
    }

    @Test
    void khongSuaMapDauVao() {
        Map<String, Object> goc = config();

        converter.convertToDatabaseColumn(goc);

        assertThat(goc.get(TelegramService.CONFIG_BOT_TOKEN)).isEqualTo(TOKEN);
        assertThat(goc.get(TelegramService.CONFIG_WEBHOOK_SECRET)).isEqualTo(SECRET);
    }

    @Test
    void docHangCuConPlaintextThiVanRaDungGiaTri() {
        Map<String, Object> cu = new LinkedHashMap<>();
        cu.put(TelegramService.CONFIG_BOT_TOKEN, TOKEN);

        Map<String, Object> loaded = converter.convertToEntityAttribute(cu);

        assertThat(loaded.get(TelegramService.CONFIG_BOT_TOKEN)).isEqualTo(TOKEN);
    }
}
