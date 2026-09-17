package iuh.fit.channelservice.policy;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.service.TelegramService;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class TelegramConfigPolicy implements ChannelConfigPolicy {

    private static final Set<String> SECRET_KEYS = Set.of(
            TelegramService.CONFIG_BOT_TOKEN,
            TelegramService.CONFIG_WEBHOOK_SECRET);

    private static final Set<String> SYSTEM_ONLY_KEYS = Set.of(
            TelegramService.CONFIG_WEBHOOK_SECRET,
            TelegramService.CONFIG_BOT_USERNAME,
            TelegramService.CONFIG_WEBHOOK_REGISTERED_AT,
            TelegramService.CONFIG_LAST_INBOUND_ERROR,
            TelegramService.CONFIG_LAST_INBOUND_ERROR_AT);

    private static final Set<String> HIDDEN_KEYS = Set.of(
            TelegramService.CONFIG_WEBHOOK_SECRET);

    @Override
    public ChannelType type() {
        return ChannelType.TELEGRAM;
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
