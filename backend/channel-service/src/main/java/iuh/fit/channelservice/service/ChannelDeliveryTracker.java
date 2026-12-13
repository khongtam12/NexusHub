package iuh.fit.channelservice.service;

import iuh.fit.channelservice.model.ChannelDeliveryStatus;
import iuh.fit.channelservice.model.ChannelInboundEvent;
import iuh.fit.channelservice.model.ChannelOutboundDelivery;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelInboundEventRepository;
import iuh.fit.channelservice.repository.ChannelOutboundDeliveryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChannelDeliveryTracker {

    private static final int MAX_STORED_ERROR_LENGTH = 500;

    private static final int STALE_PENDING_MINUTES = 5;

    private final ChannelInboundEventRepository inboundRepository;
    private final ChannelOutboundDeliveryRepository outboundRepository;

    /** Sự kiện không có mã định danh thì không chống trùng được, vẫn cho xử lý như trước. */
    public boolean claimInboundEvent(String channelId, String externalEventId) {
        if (externalEventId == null) {
            return true;
        }
        String id = ChannelInboundEvent.idOf(channelId, externalEventId);
        boolean claimed = inboundRepository.tryClaim(id, channelId, externalEventId) > 0;
        if (!claimed) {
            log.info("Bỏ qua sự kiện trùng: channelId={} externalEventId={}", channelId, externalEventId);
        }
        return claimed;
    }

    public void releaseInboundEvent(String channelId, String externalEventId) {
        if (externalEventId == null) {
            return;
        }
        try {
            inboundRepository.release(ChannelInboundEvent.idOf(channelId, externalEventId));
        } catch (Exception ex) {
            log.error("Không trả lại được quyền xử lý sự kiện {} của kênh {}: lần nền tảng gửi lại "
                    + "sẽ bị coi là trùng và tin nhắn này mất. Lỗi: {}", externalEventId, channelId, ex.getMessage());
        }
    }

    public boolean claimOutbound(String messageId, String conversationId) {
        boolean claimed = outboundRepository.tryClaim(messageId, conversationId, STALE_PENDING_MINUTES) > 0;
        if (!claimed) {
            String status = outboundRepository.findById(messageId)
                    .map(delivery -> delivery.getStatus().name())
                    .orElse("không rõ");
            log.info("Tin nhắn {} không giành được quyền gửi (trạng thái hiện tại: {}), bỏ qua lần giao này",
                    messageId, status);
        }
        return claimed;
    }

    public boolean isTracked(String messageId) {
        if (messageId == null) {
            return false;
        }
        try {
            return outboundRepository.existsById(messageId);
        } catch (Exception ex) {
            log.warn("Không tra được bản ghi gửi cho messageId={}: {}", messageId, ex.getMessage());
            return false;
        }
    }

    public int sentParts(String messageId) {
        try {
            return outboundRepository.findById(messageId).map(ChannelOutboundDelivery::getSentParts).orElse(0);
        } catch (Exception ex) {
            log.warn("Không tra được tiến độ gửi của messageId={}: {}", messageId, ex.getMessage());
            return 0;
        }
    }

    public void markPartSent(String messageId, int sentParts) {
        try {
            outboundRepository.updateSentParts(messageId, sentParts);
        } catch (Exception ex) {
            log.warn("Không ghi được tiến độ gửi của messageId={} ({} phần): {}", messageId, sentParts, ex.getMessage());
        }
    }

    public record MediaProgress(int textParts, int attachments) {}

    /** Empty means legacy progress has no safe interpretation; repository errors are not treated as zero. */
    public Optional<MediaProgress> mediaProgress(String messageId) {
        return outboundRepository.findById(messageId)
                .filter(row -> row.getSentTextParts() != null && row.getSentAttachmentParts() != null)
                .map(row -> new MediaProgress(row.getSentTextParts(), row.getSentAttachmentParts()));
    }

    public void markTextPartSent(String messageId, int parts) {
        requireCheckpoint(outboundRepository.updateSentTextParts(messageId, parts));
    }

    public void markAttachmentSent(String messageId, int parts) {
        requireCheckpoint(outboundRepository.updateSentAttachmentParts(messageId, parts));
    }

    private static void requireCheckpoint(int updated) {
        if (updated != 1) {
            throw new IllegalStateException("Outbound delivery checkpoint is unavailable");
        }
    }

    public void markSent(String messageId, TenantChannel channel, String recipientExternalId) {
        update(messageId, delivery -> {
            delivery.setStatus(ChannelDeliveryStatus.SENT);
            delivery.setChannel(channel);
            delivery.setRecipientExternalId(recipientExternalId);
            delivery.setSentAt(Instant.now());
            delivery.setLastError(null);
        });
    }

    public void markFailed(String messageId, TenantChannel channel, String recipientExternalId, String reason) {
        update(messageId, delivery -> {
            delivery.setStatus(ChannelDeliveryStatus.FAILED);
            if (channel != null) {
                delivery.setChannel(channel);
            }
            if (recipientExternalId != null) {
                delivery.setRecipientExternalId(recipientExternalId);
            }
            delivery.setLastError(abbreviate(reason));
        });
    }

    public void markSkipped(String messageId, String reason) {
        update(messageId, delivery -> {
            delivery.setStatus(ChannelDeliveryStatus.SKIPPED);
            delivery.setLastError(abbreviate(reason));
        });
    }

    private void update(String messageId, java.util.function.Consumer<ChannelOutboundDelivery> mutation) {
        try {
            Optional<ChannelOutboundDelivery> found = outboundRepository.findById(messageId);
            if (found.isEmpty()) {
                log.warn("Không tìm thấy bản ghi gửi cho messageId={}", messageId);
                return;
            }
            ChannelOutboundDelivery delivery = found.get();
            mutation.accept(delivery);
            outboundRepository.save(delivery);
        } catch (Exception ex) {
            log.warn("Không cập nhật được trạng thái gửi cho messageId={}: {}", messageId, ex.getMessage());
        }
    }

    private String abbreviate(String reason) {
        if (reason == null || reason.isBlank()) {
            return "Không rõ nguyên nhân";
        }
        return reason.length() <= MAX_STORED_ERROR_LENGTH
                ? reason
                : reason.substring(0, MAX_STORED_ERROR_LENGTH) + "...";
    }
}
