package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ZaloBotApiClient;
import iuh.fit.channelservice.model.ChannelCleanupTask;
import iuh.fit.channelservice.model.ChannelType;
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
public class ZaloBotMaintenanceScheduler {

    private static final int MAX_CLEANUP_ATTEMPTS = 10;

    private final ChannelCleanupTaskRepository cleanupTaskRepository;
    private final TenantChannelRepository tenantChannelRepository;
    private final ZaloBotApiClient zaloBotApiClient;
    private final SecretCipher secretCipher;

    @Scheduled(fixedDelayString = "${zalo-bot.maintenance.webhook-cleanup-interval-ms:600000}",
            initialDelayString = "${zalo-bot.maintenance.webhook-cleanup-initial-delay-ms:90000}")
    public void retryWebhookCleanup() {
        List<ChannelCleanupTask> tasks;
        try {
            tasks = cleanupTaskRepository.findByChannelTypeAndResolvedFalseAndAttemptsLessThan(
                    ChannelType.ZALO_BOT, MAX_CLEANUP_ATTEMPTS);
        } catch (Exception ex) {
            log.error("Không đọc được danh sách webhook Zalo Bot cần gỡ: {}", ex.getMessage());
            return;
        }
        for (ChannelCleanupTask task : tasks) {
            try {
                if (isTokenInUseAgain(task)) {
                    resolve(task, "Bot đã được kết nối lại ở một kênh, không gỡ webhook");
                    continue;
                }
                zaloBotApiClient.deleteWebhook(task.getCredential());
                resolve(task, null);
                log.info("Đã gỡ được webhook còn nợ của bot Zalo {} (từng gắn với kênh {})", task.getLabel(),
                        task.getPreviousChannelId());
            } catch (Exception ex) {
                task.setAttempts(task.getAttempts() + 1);
                task.setLastError(abbreviate(ex.getMessage()));
                cleanupTaskRepository.save(task);
                log.warn("Chưa gỡ được webhook của bot Zalo {} (lần {}): {}", task.getLabel(), task.getAttempts(),
                        ex.getMessage());
            }
        }
    }

    private void resolve(ChannelCleanupTask task, String note) {
        task.setResolved(true);
        task.setResolvedAt(Instant.now());
        task.setLastError(note);
        cleanupTaskRepository.save(task);
    }

    private boolean isTokenInUseAgain(ChannelCleanupTask task) {
        String fingerprint = secretCipher.fingerprint(task.getCredential());
        return fingerprint != null
                && tenantChannelRepository.findFirstByIdentityFingerprint(ChannelType.ZALO_BOT.name(), fingerprint)
                        .isPresent();
    }

    private static String abbreviate(String reason) {
        if (reason == null || reason.isBlank()) {
            return "Không rõ nguyên nhân";
        }
        return reason.length() <= 500 ? reason : reason.substring(0, 500) + "...";
    }
}
