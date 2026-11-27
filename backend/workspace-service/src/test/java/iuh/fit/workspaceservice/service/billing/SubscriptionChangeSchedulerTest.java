package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.billing.SubscriptionChangeStatus;
import iuh.fit.workspaceservice.repository.billing.SubscriptionChangeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubscriptionChangeSchedulerTest {
    @Mock SubscriptionChangeRepository changeRepository;
    @Mock SubscriptionService subscriptionService;

    @Test
    void appliesEveryDueChangeInTheBatch() {
        when(changeRepository.findDueIds(
                eq(SubscriptionChangeStatus.SCHEDULED),
                any(LocalDateTime.class),
                any(Pageable.class)))
                .thenReturn(List.of("change-1", "change-2"));
        var scheduler = new SubscriptionChangeScheduler(changeRepository, subscriptionService);

        scheduler.applyDueChanges();

        verify(subscriptionService).applyScheduledChange(eq("change-1"), any(LocalDateTime.class));
        verify(subscriptionService).applyScheduledChange(eq("change-2"), any(LocalDateTime.class));
    }
}
