package iuh.fit.channelservice.service;

import iuh.fit.channelservice.model.ChannelType;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@Getter
public class InboundOutboxFeatureFlags {
    @Value("${channel.inbound.outbox.facebook.enabled:true}") private boolean facebookEnabled;
    @Value("${channel.inbound.outbox.instagram.enabled:true}") private boolean instagramEnabled;
    @Value("${channel.inbound.outbox.telegram.enabled:true}") private boolean telegramEnabled;
    @Value("${channel.inbound.outbox.widget.enabled:true}") private boolean widgetEnabled;
    @Value("${channel.inbound.outbox.zalo-bot.enabled:true}") private boolean zaloBotEnabled;

    public boolean isEnabledFor(ChannelType channelType) {
        if (channelType == null) {
            return false;
        }
        return switch (channelType) {
            case FB_MESSENGER -> facebookEnabled;
            case INSTAGRAM -> instagramEnabled;
            case TELEGRAM -> telegramEnabled;
            case WEB_WIDGET -> widgetEnabled;
            case ZALO_BOT -> zaloBotEnabled;
            default -> false;
        };
    }
}
