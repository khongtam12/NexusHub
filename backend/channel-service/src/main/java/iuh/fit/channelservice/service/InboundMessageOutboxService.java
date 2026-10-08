package iuh.fit.channelservice.service;

import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import iuh.fit.channelservice.model.*;
import iuh.fit.channelservice.repository.ChannelInboundOutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@Slf4j
public class InboundMessageOutboxService {
    private final ChannelInboundOutboxRepository repository;
    private final ObjectMapper objectMapper;

    @Transactional
    public boolean enqueue(String provider, String channelId, String externalEventId, SaveMessageRequest request) {
        try {
            repository.saveAndFlush(ChannelInboundOutbox.builder().provider(provider).channelId(channelId)
                    .externalEventId(externalEventId).payloadJson(objectMapper.writeValueAsString(request))
                    .status(ChannelInboundOutboxStatus.PENDING).build());
            return true;
        } catch (DataIntegrityViolationException duplicate) {
            log.info("Ignoring duplicate inbound outbox provider={} channelId={} externalEventId={}", provider,
                    channelId, externalEventId);
            return false;
        } catch (Exception ex) {
            throw new IllegalStateException("Could not persist inbound message outbox", ex);
        }
    }
}
