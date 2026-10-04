package iuh.fit.channelservice.lifecycle;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.service.FacebookService;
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
public class FacebookChannelHandler implements ChannelLifecycleHandler {

    private final SecretCipher secretCipher;
    private final FacebookService facebookService;

    @Override
    public ChannelType type() {
        return ChannelType.FB_MESSENGER;
    }

    @Override
    public void validateAndNormalize(ChannelOperation op) {
        Map<String, Object> config = op.getConfig();
        require(config, FacebookService.CONFIG_PAGE_ACCESS_TOKEN, "Page Access Token is required.");
        require(config, FacebookService.CONFIG_PAGE_ID, "Page ID is required.");
        require(config, FacebookService.CONFIG_APP_SECRET, "App Secret is required.");
        require(config, FacebookService.CONFIG_VERIFY_TOKEN, "Verify Token is required.");
    }

    @Override
    public String identityFingerprint(Map<String, Object> config) {
        return secretCipher.fingerprint(configString(config, FacebookService.CONFIG_PAGE_ID));
    }

    @Override
    public IllegalArgumentException duplicateIdentityException() {
        return new IllegalArgumentException("Page ID nay da duoc ket noi o kenh Facebook khac.");
    }

    @Override
    public void afterCreated(ChannelOperation op) {
        facebookService.registerPageSubscription(op.getChannel());
        Map<String, Object> config = new HashMap<>(op.getChannel().getConfig());
        config.put(FacebookService.CONFIG_CONNECTED_AT, Instant.now().getEpochSecond());
        op.getChannel().setConfig(config);
        op.requestResave();
        log.info("Facebook channel created and Page subscription registered channelId={}", op.getChannel().getId());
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
