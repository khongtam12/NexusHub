package iuh.fit.channelservice.policy;

import iuh.fit.channelservice.model.ChannelType;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class WebWidgetConfigPolicy implements ChannelConfigPolicy {

    public static final String CONFIG_IDENTITY_SIGNING_KEY = "widgetIdentitySigningKey";
    public static final String CONFIG_IDENTITY_KEY_HINT = "widgetIdentityKeyHint";
    public static final String CONFIG_IDENTITY_KEY_ROTATED_AT = "widgetIdentityKeyRotatedAt";

    private static final Set<String> SECRET_KEYS = Set.of(CONFIG_IDENTITY_SIGNING_KEY);

    private static final Set<String> SYSTEM_ONLY_KEYS = Set.of(
            CONFIG_IDENTITY_SIGNING_KEY,
            CONFIG_IDENTITY_KEY_HINT,
            CONFIG_IDENTITY_KEY_ROTATED_AT);

    private static final Set<String> HIDDEN_KEYS = Set.of(
            CONFIG_IDENTITY_SIGNING_KEY,
            CONFIG_IDENTITY_KEY_HINT,
            CONFIG_IDENTITY_KEY_ROTATED_AT);

    @Override
    public ChannelType type() {
        return ChannelType.WEB_WIDGET;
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
