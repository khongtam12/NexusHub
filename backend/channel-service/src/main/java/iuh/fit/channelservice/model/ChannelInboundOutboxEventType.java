package iuh.fit.channelservice.model;

/** Event contract consumed by Message Service from the channel inbound outbox. */
public enum ChannelInboundOutboxEventType {
    MESSAGE_CREATED,
    REACTION_CHANGED
}
