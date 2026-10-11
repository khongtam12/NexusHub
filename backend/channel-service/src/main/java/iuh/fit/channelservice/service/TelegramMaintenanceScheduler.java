package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.TelegramApiClient;
import iuh.fit.channelservice.dto.telegram.TelegramWebhookInfo;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.ChannelCleanupTask;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelCleanupTaskRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.util.SecretCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class TelegramMaintenanceScheduler {

    private static final int MAX_CLEANUP_ATTEMPTS = 10;

    private final ChannelCleanupTaskRepository cleanupTaskRepository;
    private final TenantChannelRepository tenantChannelRepository;
    private final TelegramApiClient telegramApiClient;
    private final TelegramService telegramService;
    private final SecretCipher secretCipher;

    @Scheduled(fixedDelayString = "${telegram.maintenance.webhook-cleanup-interval-ms:600000}",
            initialDelayString = "${telegram.maintenance.webhook-cleanup-initial-delay-ms:60000}")
    public void goNotWebhookConNo() {
        List<ChannelCleanupTask> tasks;
        try {
            tasks = cleanupTaskRepository.findByChannelTypeAndResolvedFalseAndAttemptsLessThan(
                    ChannelType.TELEGRAM, MAX_CLEANUP_ATTEMPTS);
        } catch (Exception ex) {
            log.error("Không đọc được danh sách webhook cần gỡ: {}", ex.getMessage());
            return;
        }
        for (ChannelCleanupTask task : tasks) {
            try {
                if (isTokenInUseAgain(task)) {
                    task.setResolved(true);
                    task.setResolvedAt(Instant.now());
                    task.setLastError("Bot đã được kết nối lại ở một kênh, không gỡ webhook");
                    cleanupTaskRepository.save(task);
                    log.info("Bỏ việc gỡ webhook của bot @{}: token đang được một kênh dùng lại",
                            task.getLabel());
                    continue;
                }
                telegramApiClient.deleteWebhook(task.getCredential());
                task.setResolved(true);
                task.setResolvedAt(Instant.now());
                task.setLastError(null);
                cleanupTaskRepository.save(task);
                log.info("Đã gỡ được webhook còn nợ của bot @{} (từng gắn với kênh {})",
                        task.getLabel(), task.getPreviousChannelId());
            } catch (Exception ex) {
                task.setAttempts(task.getAttempts() + 1);
                task.setLastError(abbreviate(ex.getMessage()));
                cleanupTaskRepository.save(task);
                if (task.getAttempts() >= MAX_CLEANUP_ATTEMPTS) {
                    log.error("Bỏ cuộc sau {} lần gỡ webhook của bot @{} (từng gắn với kênh {}). "
                            + "Cần gỡ thủ công bằng BotFather, nếu không bot vẫn gọi về một kênh "
                            + "không còn dùng nó. Lỗi gần nhất: {}",
                            task.getAttempts(), task.getLabel(), task.getPreviousChannelId(), ex.getMessage());
                } else {
                    log.warn("Chưa gỡ được webhook của bot @{} (lần {}): {}",
                            task.getLabel(), task.getAttempts(), ex.getMessage());
                }
            }
        }
    }

    @Scheduled(fixedDelayString = "${telegram.maintenance.reconcile-interval-ms:1800000}",
            initialDelayString = "${telegram.maintenance.reconcile-initial-delay-ms:120000}")
    public void raSoatWebhook() {
        List<TenantChannel> channels;
        try {
            channels = tenantChannelRepository.findByChannelType(ChannelType.TELEGRAM);
        } catch (Exception ex) {
            log.error("Không đọc được danh sách kênh Telegram để rà soát: {}", ex.getMessage());
            return;
        }
        for (TenantChannel channel : channels) {
            if (!channel.isActive() || !telegramService.isConfigured(channel)) {
                continue;
            }
            try {
                String expectedUrl = telegramService.expectedWebhookUrl(channel);
                if (expectedUrl == null) {
                    continue;
                }
                TelegramWebhookInfo info = telegramApiClient.getWebhookInfo(
                        telegramService.botTokenOf(channel));
                String currentUrl = info != null ? info.getUrl() : null;
                if (!expectedUrl.equals(currentUrl)) {
                    log.error("Webhook lệch cho channelId={}: Telegram đang trỏ về '{}' nhưng phải là '{}'. "
                            + "Kênh này KHÔNG nhận được tin nhắn của khách. Nguyên nhân thường gặp: URL công "
                            + "khai đã đổi, hoặc một kênh khác đang dùng chung bot token này.",
                            channel.getId(), currentUrl, expectedUrl);
                } else if (telegramService.isMaxConnectionsOutdated(info.getMaxConnections())) {
                    log.warn("Webhook của channelId={} đang để Telegram mở {} kết nối song song, khác cấu hình "
                            + "hiện tại: tin có thể tới sai thứ tự và tạo trùng contact. Bấm Kết nối lại để áp dụng.",
                            channel.getId(), info.getMaxConnections());
                } else if (telegramService.isAllowedUpdatesOutdated(info.getAllowedUpdates())) {
                    log.warn("Webhook của channelId={} chưa đăng ký nhận cảm xúc (allowed_updates={}): cảm xúc "
                            + "của khách không vào Inbox. Bấm Kết nối lại để áp dụng.",
                            channel.getId(), info.getAllowedUpdates());
                }
            } catch (Exception ex) {
                log.warn("Không rà soát được webhook của channelId={}: {}", channel.getId(), ex.getMessage());
            }
        }
    }

    private boolean isTokenInUseAgain(ChannelCleanupTask task) {
        String fingerprint = secretCipher.fingerprint(task.getCredential());
        return fingerprint != null
                && tenantChannelRepository.findFirstByIdentityFingerprint(ChannelType.TELEGRAM.name(), fingerprint)
                        .isPresent();
    }

    private String abbreviate(String reason) {
        if (reason == null || reason.isBlank()) {
            return "Không rõ nguyên nhân";
        }
        return reason.length() <= 500 ? reason : reason.substring(0, 500) + "...";
    }
}
