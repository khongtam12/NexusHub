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

@Component
@RequiredArgsConstructor
@Slf4j
public class TenantPurgeScheduler {

    private final TenantRepository tenantRepository;

    @Scheduled(cron = "0 0 2 * * ?")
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
