package iuh.fit.channelservice.policy;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.service.FacebookService;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class FacebookConfigPolicy implements ChannelConfigPolicy {

    private static final Set<String> SECRET_KEYS = Set.of(
            FacebookService.CONFIG_PAGE_ACCESS_TOKEN,
            FacebookService.CONFIG_APP_SECRET);

    private static final Set<String> SYSTEM_ONLY_KEYS = Set.of(
            FacebookService.CONFIG_CONNECTED_AT,
            FacebookService.CONFIG_LAST_INBOUND_ERROR,
            FacebookService.CONFIG_LAST_INBOUND_ERROR_AT);

    private static final Set<String> HIDDEN_KEYS = Set.of(
            FacebookService.CONFIG_APP_SECRET);

    @Override
    public ChannelType type() {
        return ChannelType.FB_MESSENGER;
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
