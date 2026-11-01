package iuh.fit.channelservice.service;

import iuh.fit.channelservice.dto.chat.MediaContent;

@FunctionalInterface
public interface MediaSource {

    MediaContent open(long maxBytes);
}
