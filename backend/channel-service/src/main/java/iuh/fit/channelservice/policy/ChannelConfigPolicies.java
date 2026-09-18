package iuh.fit.channelservice.policy;

import iuh.fit.channelservice.model.ChannelType;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

@Component
public class ChannelConfigPolicies {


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
