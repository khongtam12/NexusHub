package iuh.fit.channelservice.lifecycle;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.service.InstagramService;
import iuh.fit.channelservice.util.SecretCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class InstagramChannelHandler implements ChannelLifecycleHandler {

    private final SecretCipher secretCipher;
    private final InstagramService instagramService;

    @Override
    public ChannelType type() {
        return ChannelType.INSTAGRAM;
    }

    @Override
    public void validateAndNormalize(ChannelOperation op) {
        Map<String, Object> config = op.getConfig();
        require(config, InstagramService.CONFIG_ACCESS_TOKEN, "Instagram Access Token is required.");
        require(config, InstagramService.CONFIG_IG_USER_ID, "Instagram Account ID (user_id) is required.");
    }

    @Override
    public String identityFingerprint(Map<String, Object> config) {
        return secretCipher.fingerprint(configString(config, InstagramService.CONFIG_IG_USER_ID));
    }

    @Override
    public IllegalArgumentException duplicateIdentityException() {
        return new IllegalArgumentException("This Instagram account is already connected to another channel.");
    }

    @Override
    public void afterCreated(ChannelOperation op) {
        boolean subscribed = instagramService.registerAccountSubscription(op.getChannel());
        Map<String, Object> config = new HashMap<>(op.getChannel().getConfig());
        config.put(InstagramService.CONFIG_CONNECTED_AT, Instant.now().getEpochSecond());
        config.put(InstagramService.CONFIG_WEBHOOK_SUBSCRIBED, subscribed);
        config.put(InstagramService.CONFIG_TOKEN_STATUS, InstagramService.TOKEN_STATUS_ACTIVE);
        op.getChannel().setConfig(config);
        op.requestResave();
        log.info("Instagram channel created channelId={} webhookSubscribed={}", op.getChannel().getId(), subscribed);
    }

    private void require(Map<String, Object> config, String key, String message) {
        String value = configString(config, key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
    }

    private static String configString(Map<String, Object> config, String key) {
        Object value = config != null ? config.get(key) : null;
        return value != null ? String.valueOf(value).trim() : null;
    }
}

