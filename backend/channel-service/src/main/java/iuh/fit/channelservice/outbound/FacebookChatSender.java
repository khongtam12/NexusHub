package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.service.FacebookService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.function.IntConsumer;

@Component
@RequiredArgsConstructor
public class FacebookChatSender implements ChatChannelSender {

    private final FacebookService facebookService;

    @Override
    public ChannelType type() {
        return ChannelType.FB_MESSENGER;
    }

    @Override
    public String displayName() {
        return "Facebook Messenger";
    }

    @Override
    public void sendText(TenantChannel channel, String recipientExternalId, String text,
            int alreadySentParts, IntConsumer onPartSent) {
        facebookService.sendOutboundText(channel, recipientExternalId, text, alreadySentParts, onPartSent);
    }
}
