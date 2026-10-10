package iuh.fit.channelservice.service;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@Getter
public class InboundOutboxFeatureFlags {
    @Value("${channel.inbound.outbox.facebook.enabled:true}") private boolean facebookEnabled;
    @Value("${channel.inbound.outbox.telegram.enabled:true}") private boolean telegramEnabled;
    @Value("${channel.inbound.outbox.widget.enabled:true}") private boolean widgetEnabled;
}
