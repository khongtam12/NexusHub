package iuh.fit.channelservice.policy;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.service.InstagramService;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class InstagramConfigPolicy implements ChannelConfigPolicy {

    private static final Set<String> SECRET_KEYS = Set.of(
            InstagramService.CONFIG_ACCESS_TOKEN,
            InstagramService.CONFIG_APP_SECRET);

    private static final Set<String> SYSTEM_ONLY_KEYS = Set.of(
            InstagramService.CONFIG_CONNECTED_AT,
            InstagramService.CONFIG_TOKEN_EXPIRES_AT,
            InstagramService.CONFIG_TOKEN_STATUS,
            InstagramService.CONFIG_WEBHOOK_SUBSCRIBED,
            InstagramService.CONFIG_LAST_INBOUND_ERROR,
            InstagramService.CONFIG_LAST_INBOUND_ERROR_AT);

    private static final Set<String> HIDDEN_KEYS = Set.of(
            InstagramService.CONFIG_APP_SECRET);

    @Override
    public ChannelType type() {
        return ChannelType.INSTAGRAM;
    }

    @Override
    public Set<String> secretKeys() {
        return SECRET_KEYS;
    }

    @Override
    public Set<String> systemOnlyKeys() {
        return SYSTEM_ONLY_KEYS;
    }

    @Override
    public Set<String> hiddenKeys() {
        return HIDDEN_KEYS;
    }
}

