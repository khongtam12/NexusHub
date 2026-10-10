package iuh.fit.channelservice.service;

import iuh.fit.channelservice.dto.response.InboundOutboxAdminResponse;
import iuh.fit.channelservice.model.ChannelInboundOutbox;
import iuh.fit.channelservice.model.ChannelInboundOutboxStatus;
import iuh.fit.channelservice.repository.ChannelInboundOutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.List;

@Service @RequiredArgsConstructor
public class InboundOutboxAdminService {
    private final ChannelInboundOutboxRepository repository;
    public List<InboundOutboxAdminResponse> list(ChannelInboundOutboxStatus status, int limit) {
        return repository.findByStatusOrderByCreatedAtAsc(status, PageRequest.of(0, Math.min(Math.max(limit, 1), 200))).stream()
                .map(InboundOutboxAdminResponse::from).toList();
    }
    @Transactional public void replay(String id) {
        ChannelInboundOutbox event = repository.findById(id).orElseThrow(() -> new IllegalArgumentException("Inbound outbox event not found"));
        if (event.getStatus() == ChannelInboundOutboxStatus.PUBLISHED) throw new IllegalStateException("Published event cannot be replayed");
        event.setStatus(ChannelInboundOutboxStatus.PENDING); event.setRetryCount(0); event.setNextRetryAt(Instant.now()); event.setLastError(null);
    }
}
