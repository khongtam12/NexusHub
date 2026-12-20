package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.billing.SubscriptionAccessMode;
import iuh.fit.workspaceservice.model.billing.SubscriptionStatus;

import java.time.LocalDateTime;
import java.util.Map;

public record ResolvedEntitlements(
                String planCode,
                int planVersion,
                SubscriptionStatus subscriptionStatus,
                SubscriptionAccessMode accessMode,
                Map<String, Boolean> features,
                Map<String, QuotaValue> quotas,
                LocalDateTime currentPeriodStart,
                LocalDateTime currentPeriodEnd,
                long aiCreditsAdjustmentDelta,
                long aiCreditsTopupGrantedMicro) {
        public ResolvedEntitlements(
                        String planCode,
                        int planVersion,
                        SubscriptionStatus subscriptionStatus,
                        SubscriptionAccessMode accessMode,
                        Map<String, Boolean> features,
                        Map<String, QuotaValue> quotas,
                        LocalDateTime currentPeriodStart,
                        LocalDateTime currentPeriodEnd,
                        long aiCreditsAdjustmentDelta) {
                this(planCode, planVersion, subscriptionStatus, accessMode, features, quotas,
                                currentPeriodStart, currentPeriodEnd, aiCreditsAdjustmentDelta, 0L);
        }

        public ResolvedEntitlements(
                        String planCode,
                        int planVersion,
                        SubscriptionStatus subscriptionStatus,
                        SubscriptionAccessMode accessMode,
                        Map<String, Boolean> features,
                        Map<String, QuotaValue> quotas) {
                this(planCode, planVersion, subscriptionStatus, accessMode, features, quotas, null, null, 0L, 0L);
        }

        public ResolvedEntitlements(
                        String planCode,
                        int planVersion,
                        Map<String, Boolean> features,
                        Map<String, QuotaValue> quotas) {
                this(planCode, planVersion, SubscriptionStatus.ACTIVE, SubscriptionAccessMode.FULL,
                                features, quotas, null, null, 0L, 0L);
        }

        public record QuotaValue(Long limit, boolean unlimited) {
        }
}
