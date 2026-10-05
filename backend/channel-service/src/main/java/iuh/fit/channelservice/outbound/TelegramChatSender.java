package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.service.TelegramService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.function.IntConsumer;

@Component
@RequiredArgsConstructor
public class TelegramChatSender implements ChatChannelSender {

    private final TelegramService telegramService;

    @Override
    public ChannelType type() {
        return ChannelType.TELEGRAM;
    }

    @Override
    public String displayName() {
        return "Telegram";
    }

    @Override
    public String sendText(TenantChannel channel, String recipientExternalId, String text,
            int alreadySentParts, IntConsumer onPartSent) {
        telegramService.sendOutboundText(channel, recipientExternalId, text, alreadySentParts, onPartSent);
        return null;
    }
}
