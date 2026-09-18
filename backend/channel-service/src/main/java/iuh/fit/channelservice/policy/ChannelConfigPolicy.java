package iuh.fit.channelservice.policy;

import iuh.fit.channelservice.model.ChannelType;

import java.util.Set;


public interface ChannelConfigPolicy {

    ChannelType type();

    Set<String> secretKeys();

    Set<String> systemOnlyKeys();

    Set<String> hiddenKeys();
}
