package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.repository.TenantRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Khoá vĩnh viễn đường tự phục hồi khi tenant đã quá cửa sổ 14 ngày — chỉ đổi status sang
 * DELETED, KHÔNG xoá bản ghi, KHÔNG gọi service khác (khác hẳn ChannelPurgeScheduler vốn xoá
 * cứng). Purge dữ liệu thật xuyên service là việc của một cơ chế saga/outbox riêng, ngoài
 * phạm vi hôm nay.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TenantPurgeScheduler {

    private final TenantRepository tenantRepository;

    @Scheduled(cron = "0 0 2 * * ?") // 2:00 AM hàng ngày
    @Transactional
    public void purgeExpiredDeletions() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        List<Tenant> expired = tenantRepository.findByStatusAndDeletedAtLessThanEqual(TenantStatus.DELETING, now);

        if (!expired.isEmpty()) {
            expired.forEach(tenant -> tenant.setStatus(TenantStatus.DELETED));
            tenantRepository.saveAll(expired);
            log.info("[TenantPurgeScheduler] Chuyển {} tenant quá hạn khôi phục sang DELETED", expired.size());
        }
    }
}
