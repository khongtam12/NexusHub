package iuh.fit.channelservice.service;

import iuh.fit.channelservice.model.TelegramDeliveryStatus;
import iuh.fit.channelservice.model.TelegramInboundUpdate;
import iuh.fit.channelservice.model.TelegramOutboundDelivery;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TelegramInboundUpdateRepository;
import iuh.fit.channelservice.repository.TelegramOutboundDeliveryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class TelegramDeliveryTracker {

    private static final int MAX_STORED_ERROR_LENGTH = 500;

    private static final int STALE_PENDING_MINUTES = 5;

    private final TelegramInboundUpdateRepository inboundRepository;
    private final TelegramOutboundDeliveryRepository outboundRepository;

    public boolean claimInboundUpdate(String channelId, Long updateId) {
        if (updateId == null) {
            return true;
        }
        String id = TelegramInboundUpdate.idOf(channelId, updateId);
        boolean claimed = inboundRepository.tryClaim(id, channelId, updateId) > 0;
        if (!claimed) {
            log.info("Bỏ qua update Telegram trùng: channelId={} updateId={}", channelId, updateId);
        }
        return claimed;
    }

    public void releaseInboundUpdate(String channelId, Long updateId) {
        if (updateId == null) {
            return;
        }
        try {
            inboundRepository.release(TelegramInboundUpdate.idOf(channelId, updateId));
        } catch (Exception ex) {
            log.error("Không trả lại được quyền xử lý update {} của kênh {}: lần Telegram gửi lại "
                    + "sẽ bị coi là trùng và tin nhắn này mất. Lỗi: {}", updateId, channelId, ex.getMessage());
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
            return outboundRepository.findById(messageId).map(TelegramOutboundDelivery::getSentParts).orElse(0);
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

    public void markSent(String messageId, TenantChannel channel, String chatId) {
        update(messageId, delivery -> {
            delivery.setStatus(TelegramDeliveryStatus.SENT);
            delivery.setChannel(channel);
            delivery.setChatId(chatId);
            delivery.setSentAt(Instant.now());
            delivery.setLastError(null);
        });
    }

    public void markFailed(String messageId, TenantChannel channel, String chatId, String reason) {
        update(messageId, delivery -> {
            delivery.setStatus(TelegramDeliveryStatus.FAILED);
            if (channel != null) {
                delivery.setChannel(channel);
            }
            if (chatId != null) {
                delivery.setChatId(chatId);
            }
            delivery.setLastError(abbreviate(reason));
        });
    }

    public void markSkipped(String messageId, String reason) {
        update(messageId, delivery -> {
            delivery.setStatus(TelegramDeliveryStatus.SKIPPED);
            delivery.setLastError(abbreviate(reason));
        });
    }

    private void update(String messageId, java.util.function.Consumer<TelegramOutboundDelivery> mutation) {
        try {
            Optional<TelegramOutboundDelivery> found = outboundRepository.findById(messageId);
            if (found.isEmpty()) {
                log.warn("Không tìm thấy bản ghi gửi cho messageId={}", messageId);
                return;
            }
            TelegramOutboundDelivery delivery = found.get();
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
