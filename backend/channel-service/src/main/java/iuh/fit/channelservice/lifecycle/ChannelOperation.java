package iuh.fit.channelservice.lifecycle;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import lombok.Getter;
import lombok.Setter;

import java.util.HashMap;
import java.util.Map;

/**
 * Trạng thái của một lần tạo / sửa / bật tắt / xoá kênh, đi qua các hook của
 * {@link ChannelLifecycleHandler}. Handler cần nhớ gì giữa các hook (ví dụ đã đăng ký
 * webhook chưa) thì ghi vào {@link #flag} / {@link #isFlagged}.
 */
@Getter
public final class ChannelOperation {

    private final ChannelType channelType;
    private final boolean create;

    /** Config đang được dựng; khi sửa kênh đây chính là map gán vào kênh. Có thể null khi bật tắt / xoá. */
    private final Map<String, Object> config;

    /** Bản chụp config trước khi áp request. Rỗng khi tạo mới. */
    private final Map<String, Object> previousConfig;

    private final boolean wasActive;
    private final boolean nextActive;

    /** Tạo mới: null lúc kiểm tra config, có giá trị từ sau lần lưu đầu tiên. */
    @Setter
    private TenantChannel channel;

    @Setter
    private TenantChannel savedChannel;

    private boolean resaveRequested;

    private final Map<String, Boolean> flags = new HashMap<>();

    private ChannelOperation(ChannelType channelType, boolean create, Map<String, Object> config,
            Map<String, Object> previousConfig, boolean wasActive, boolean nextActive, TenantChannel channel) {
        this.channelType = channelType;
        this.create = create;
        this.config = config;
        this.previousConfig = previousConfig;
        this.wasActive = wasActive;
        this.nextActive = nextActive;
        this.channel = channel;
    }

    public static ChannelOperation forCreate(ChannelType channelType, Map<String, Object> config) {
        return new ChannelOperation(channelType, true, config, Map.of(), false, true, null);
    }

    public static ChannelOperation forUpdate(TenantChannel channel, Map<String, Object> config,
            Map<String, Object> previousConfig, boolean nextActive) {
        return new ChannelOperation(channel.getChannelType(), false, config, previousConfig,
                channel.isActive(), nextActive, channel);
    }

    /** Bật tắt hoặc xoá: không đổi config. */
    public static ChannelOperation forExisting(TenantChannel channel, boolean nextActive) {
        Map<String, Object> snapshot = channel.getConfig() != null ? new HashMap<>(channel.getConfig()) : Map.of();
        return new ChannelOperation(channel.getChannelType(), false, channel.getConfig(), snapshot,
                channel.isActive(), nextActive, channel);
    }

    public boolean activeChanged() {
        return wasActive != nextActive;
    }

    /** Handler đã sửa kênh sau lần lưu đầu của saga tạo kênh và cần lưu lại. */
    public void requestResave() {
        this.resaveRequested = true;
    }

    public void flag(String name) {
        flags.put(name, true);
    }

    public boolean isFlagged(String name) {
        return Boolean.TRUE.equals(flags.get(name));
    }
}
