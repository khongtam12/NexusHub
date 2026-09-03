package iuh.fit.channelservice.service;

import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class ChannelPurgeScheduler {

    private final TenantChannelRepository repository;


    @Scheduled(cron = "0 0 2 * * ?") // 2:00 AM hàng ngày
    @Transactional
    public void purgeExpiredChannels() {
        LocalDateTime cutoffDate = LocalDateTime.now().minusDays(30);

        List<TenantChannel> expiredChannels = repository.findByDeletedAtBefore(cutoffDate);

        if (!expiredChannels.isEmpty()) {
            log.info("[ChannelPurgeScheduler] Tìm thấy {} kênh đã xóa mềm quá 30 ngày. Đang tiến hành XÓA CỨNG...", expiredChannels.size());


            repository.deleteAll(expiredChannels);

            log.info("[ChannelPurgeScheduler] Xóa cứng hoàn tất!");
        }
    }
}
