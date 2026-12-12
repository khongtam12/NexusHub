package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.billing.SubscriptionChangeStatus;
import iuh.fit.workspaceservice.repository.billing.SubscriptionChangeRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class SubscriptionChangeScheduler {
    static final int BATCH_SIZE = 100;

    private final SubscriptionChangeRepository changeRepository;
    private final TenantSubscriptionRepository subscriptionRepository;
    private final SubscriptionService subscriptionService;

    @Scheduled(fixedDelayString = "${subscription.change-processor.fixed-delay-ms:60000}")
    public void applyDueChanges() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);

        List<String> dueIds = changeRepository.findDueIds(
                SubscriptionChangeStatus.SCHEDULED, now, PageRequest.of(0, BATCH_SIZE));

        for (String changeId : dueIds) {
            try {
                subscriptionService.applyScheduledChange(changeId, now);
            } catch (RuntimeException exception) {

                log.error("Could not apply scheduled subscription change id={}", changeId, exception);
            }
        }
        expireOverdueSubscriptions(now);
    }

    public void expireOverdueSubscriptions(LocalDateTime now) {
        LocalDateTime pastDueCutoff = now.minusDays(EntitlementService.PAST_DUE_GRACE_DAYS);
        List<String> overdueTenantIds = subscriptionRepository.findOverdueTenantIds(
                now, pastDueCutoff, PageRequest.of(0, BATCH_SIZE));
        for (String tenantId : overdueTenantIds) {
            try {
                subscriptionService.expireIfOverdue(tenantId, now);
            } catch (RuntimeException exception) {
                log.error("Could not expire overdue subscription tenantId={}", tenantId, exception);
            }
        }
    }
}
