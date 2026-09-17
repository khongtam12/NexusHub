package iuh.fit.channelservice.policy;

import iuh.fit.channelservice.model.ChannelType;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Gom khai báo khoá config của mọi loại kênh.
 *
 * Trả về hợp của tất cả các kênh chứ không tách theo loại: converter không biết dòng
 * đang đọc thuộc loại kênh nào, và việc che / chặn một khoá bí mật ở cả những kênh
 * không dùng nó thì vô hại, còn bỏ sót thì lộ secret.
 */
@Component
public class ChannelConfigPolicies {

    /**
     * Dấu vân tay danh tính của kênh (Telegram: HMAC của bot token), dùng cho unique
     * index chặn hai kênh cùng một bot. Chung cho mọi kênh nên luôn là khoá hệ thống và
     * luôn bị giấu; không mã hoá vì index phải so sánh được giá trị.
     */
    public static final String IDENTITY_FINGERPRINT = "identityFingerprint";

    private final Set<String> secretKeys;
    private final Set<String> systemOnlyKeys;
    private final Set<String> hiddenKeys;

    public ChannelConfigPolicies(List<ChannelConfigPolicy> policies) {
        Set<ChannelType> seen = EnumSet.noneOf(ChannelType.class);
        for (ChannelConfigPolicy policy : policies) {
            if (!seen.add(policy.type())) {
                throw new IllegalStateException("Có nhiều hơn một ChannelConfigPolicy cho kênh " + policy.type());
            }
        }
        this.secretKeys = union(policies, ChannelConfigPolicy::secretKeys);
        this.systemOnlyKeys = union(policies, ChannelConfigPolicy::systemOnlyKeys, IDENTITY_FINGERPRINT);
        this.hiddenKeys = union(policies, ChannelConfigPolicy::hiddenKeys, IDENTITY_FINGERPRINT);
    }

    public Set<String> secretKeys() {
        return secretKeys;
    }

    public Set<String> systemOnlyKeys() {
        return systemOnlyKeys;
    }

    public Set<String> hiddenKeys() {
        return hiddenKeys;
    }

    private static Set<String> union(List<ChannelConfigPolicy> policies,
            Function<ChannelConfigPolicy, Set<String>> keys, String... commonKeys) {
        Set<String> result = new HashSet<>(List.of(commonKeys));
        for (ChannelConfigPolicy policy : policies) {
            result.addAll(keys.apply(policy));
        }
        return Set.copyOf(result);
    }
}
