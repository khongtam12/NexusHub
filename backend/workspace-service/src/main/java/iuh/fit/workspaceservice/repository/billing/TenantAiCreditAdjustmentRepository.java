package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.TenantAiCreditAdjustment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface TenantAiCreditAdjustmentRepository extends JpaRepository<TenantAiCreditAdjustment, String> {

    List<TenantAiCreditAdjustment> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    @Query("""
            SELECT COALESCE(SUM(a.creditsDelta), 0)
            FROM TenantAiCreditAdjustment a
            WHERE a.tenantId = :tenantId
              AND (a.expiresAt IS NULL OR a.expiresAt > :now)
            """)
    long sumActiveDelta(@Param("tenantId") String tenantId, @Param("now") LocalDateTime now);

    @Query("""
            SELECT COALESCE(SUM(a.creditsDelta), 0)
            FROM TenantAiCreditAdjustment a
            WHERE a.tenantId = :tenantId
              AND (a.expiresAt IS NULL OR a.expiresAt > :now)
              AND (a.billingPeriodStart IS NULL OR a.billingPeriodStart = :periodStart)
            """)
    long sumActiveDeltaForPeriod(
            @Param("tenantId") String tenantId,
            @Param("periodStart") LocalDateTime periodStart,
            @Param("now") LocalDateTime now);

    default long sumActiveDeltaForPeriodOrAll(
            String tenantId,
            LocalDateTime periodStart,
            LocalDateTime now) {
        if (periodStart == null) {
            return sumActiveDelta(tenantId, now);
        }
        return sumActiveDeltaForPeriod(tenantId, periodStart, now);
    }
}

