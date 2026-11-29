package iuh.fit.channelservice.policy;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.service.ZaloBotService;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class ZaloBotConfigPolicy implements ChannelConfigPolicy {

    private static final Set<String> SECRET_KEYS = Set.of(
            ZaloBotService.CONFIG_BOT_TOKEN,
            ZaloBotService.CONFIG_WEBHOOK_SECRET);

    private static final Set<String> SYSTEM_ONLY_KEYS = Set.of(
            ZaloBotService.CONFIG_WEBHOOK_SECRET,
            ZaloBotService.CONFIG_BOT_ID,
            ZaloBotService.CONFIG_BOT_NAME,
            ZaloBotService.CONFIG_ACCOUNT_TYPE,
            ZaloBotService.CONFIG_WEBHOOK_REGISTERED_AT,
            ZaloBotService.CONFIG_LAST_INBOUND_ERROR,
            ZaloBotService.CONFIG_LAST_INBOUND_ERROR_AT);

    private static final Set<String> HIDDEN_KEYS = Set.of(
            ZaloBotService.CONFIG_WEBHOOK_SECRET);

    @Override
    public ChannelType type() {
        return ChannelType.ZALO_BOT;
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
