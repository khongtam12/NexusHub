package iuh.fit.channelservice.service;

import iuh.fit.channelservice.model.ChannelDeliveryStatus;
import iuh.fit.channelservice.model.ChannelInboundOutboxStatus;
import iuh.fit.channelservice.repository.ChannelCleanupTaskRepository;
import iuh.fit.channelservice.repository.ChannelInboundEventRepository;
import iuh.fit.channelservice.repository.ChannelInboundOutboxRepository;
import iuh.fit.channelservice.repository.ChannelOutboundDeliveryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Dọn dữ liệu vận hành cũ dùng chung cho mọi kênh chat. Property cũ telegram.maintenance.*
 * vẫn được đọc làm giá trị dự phòng để không phải đổi cấu hình đang chạy.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ChannelMaintenanceScheduler {

    private static final Duration KEEP_RESOLVED_TASKS = Duration.ofDays(30);

    private final ChannelInboundEventRepository inboundEventRepository;
    private final ChannelInboundOutboxRepository inboundOutboxRepository;
    private final ChannelCleanupTaskRepository cleanupTaskRepository;
    private final ChannelOutboundDeliveryRepository outboundDeliveryRepository;
    private final InstagramService instagramService;

    @Value("${channel.maintenance.inbound-retention-days:${telegram.maintenance.inbound-retention-days:7}}")
    private int inboundRetentionDays;

    @Value("${channel.maintenance.delivery-retention-days:${telegram.maintenance.delivery-retention-days:30}}")
    private int deliveryRetentionDays;

    @Value("${channel.maintenance.failed-delivery-retention-days:${telegram.maintenance.failed-delivery-retention-days:90}}")
    private int failedDeliveryRetentionDays;

    @Value("${channel.maintenance.inbound-outbox-retention-days:30}")
    private int inboundOutboxRetentionDays;

    @Scheduled(cron = "${channel.maintenance.cleanup-cron:${telegram.maintenance.cleanup-cron:0 15 3 * * *}}")
    public void donDuLieuCu() {
        try {
            Instant threshold = Instant.now().minus(Duration.ofDays(inboundRetentionDays));
            int deleted = inboundEventRepository.deleteProcessedBefore(threshold);
            if (deleted > 0) {
                log.info("Đã dọn {} bản ghi chống trùng inbound cũ hơn {} ngày", deleted, inboundRetentionDays);
            }

            int deletedOutbox = inboundOutboxRepository.deletePublishedBefore(ChannelInboundOutboxStatus.PUBLISHED,
                    Instant.now().minus(Duration.ofDays(inboundOutboxRetentionDays)));
            if (deletedOutbox > 0) {
                log.info("Deleted {} published inbound outbox records older than {} days", deletedOutbox,
                        inboundOutboxRetentionDays);
            }

            long removedTasks = cleanupTaskRepository
                    .deleteByResolvedTrueAndResolvedAtBefore(Instant.now().minus(KEEP_RESOLVED_TASKS));
            if (removedTasks > 0) {
                log.info("Đã dọn {} việc dọn dẹp kênh đã hoàn tất", removedTasks);
            }

            int oldDeliveries = outboundDeliveryRepository.deleteByStatusCreatedBefore(
                    List.of(ChannelDeliveryStatus.SENT.name(), ChannelDeliveryStatus.SKIPPED.name()),
                    Instant.now().minus(Duration.ofDays(deliveryRetentionDays)));
            int oldFailures = outboundDeliveryRepository.deleteByStatusCreatedBefore(
                    List.of(ChannelDeliveryStatus.FAILED.name()),
                    Instant.now().minus(Duration.ofDays(failedDeliveryRetentionDays)));
            if (oldDeliveries + oldFailures > 0) {
                log.info("Đã dọn {} bản ghi gửi tin cũ ({} bản ghi thất bại)", oldDeliveries + oldFailures, oldFailures);
            }
        } catch (Exception ex) {
            log.error("Lỗi khi dọn dữ liệu cũ của các kênh: {}", ex.getMessage(), ex);
        }
    }

    @Scheduled(cron = "${instagram.token.refresh-cron:0 30 3 * * *}")
    public void refreshInstagramTokens() {
        try {
            instagramService.refreshExpiringTokens();
        } catch (Exception ex) {
            log.error("Lỗi khi tự động làm mới token Instagram: {}", ex.getMessage(), ex);
        }
    }
}
