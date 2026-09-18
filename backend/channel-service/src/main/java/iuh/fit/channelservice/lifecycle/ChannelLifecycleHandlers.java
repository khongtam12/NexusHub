package iuh.fit.channelservice.lifecycle;

import iuh.fit.channelservice.model.ChannelType;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class ChannelLifecycleHandlers {

    private final Map<ChannelType, ChannelLifecycleHandler> handlers = new EnumMap<>(ChannelType.class);

    public ChannelLifecycleHandlers(List<ChannelLifecycleHandler> handlers) {
        for (ChannelLifecycleHandler handler : handlers) {
            if (this.handlers.putIfAbsent(handler.type(), handler) != null) {
                throw new IllegalStateException("Có nhiều hơn một ChannelLifecycleHandler cho kênh " + handler.type());
            }
        }
    }

    /** Loại kênh không có logic riêng (ví dụ Web Widget) dùng handler không làm gì. */
    public ChannelLifecycleHandler forType(ChannelType type) {
        ChannelLifecycleHandler handler = type != null ? handlers.get(type) : null;
        return handler != null ? handler : new NoOpHandler(type);
    }

    private record NoOpHandler(ChannelType type) implements ChannelLifecycleHandler {
    }
}
