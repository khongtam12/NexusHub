package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.model.ChannelType;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class ChatChannelSenders {

    private final Map<ChannelType, ChatChannelSender> senders = new EnumMap<>(ChannelType.class);

    public ChatChannelSenders(List<ChatChannelSender> senders) {
        for (ChatChannelSender sender : senders) {
            if (this.senders.putIfAbsent(sender.type(), sender) != null) {
                throw new IllegalStateException("Có nhiều hơn một ChatChannelSender cho kênh " + sender.type());
            }
        }
    }

    public Optional<ChatChannelSender> find(ChannelType type) {
        return type != null ? Optional.ofNullable(senders.get(type)) : Optional.empty();
    }

    /** Loại kênh lưu dạng chuỗi ở service khác; giá trị lạ thì coi như không gửi được. */
    public Optional<ChatChannelSender> find(String type) {
        if (type == null || type.isBlank()) {
            return Optional.empty();
        }
        try {
            return find(ChannelType.valueOf(type));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
