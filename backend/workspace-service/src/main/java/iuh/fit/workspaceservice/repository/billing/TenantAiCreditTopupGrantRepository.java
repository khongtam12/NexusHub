package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.TenantAiCreditTopupGrant;
import iuh.fit.workspaceservice.model.billing.TopupGrantStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface TenantAiCreditTopupGrantRepository extends JpaRepository<TenantAiCreditTopupGrant, String> {

    Optional<TenantAiCreditTopupGrant> findByTopupOrderId(String topupOrderId);

    List<TenantAiCreditTopupGrant> findTop20ByTenantIdOrderByCreatedAtDesc(String tenantId);

    @Query("""
            SELECT COALESCE(SUM(g.grantedMicroCredits), 0)
            FROM TenantAiCreditTopupGrant g
            WHERE g.tenantId = :tenantId
              AND g.status = :status
              AND g.expiresAt > :now
            """)
    long sumActiveGrantedMicro(
            @Param("tenantId") String tenantId,
            @Param("status") TopupGrantStatus status,
            @Param("now") LocalDateTime now);

    @Query("""
            SELECT COALESCE(SUM(g.grantedMicroCredits), 0)
            FROM TenantAiCreditTopupGrant g
            WHERE g.tenantId = :tenantId
              AND g.status = :status
              AND g.billingPeriodStart = :periodStart
              AND g.expiresAt > :now
            """)
    long sumActiveGrantedMicroForPeriod(
            @Param("tenantId") String tenantId,
            @Param("status") TopupGrantStatus status,
            @Param("periodStart") LocalDateTime periodStart,
            @Param("now") LocalDateTime now);

    default long sumActiveGrantedMicroForPeriodOrAll(
            String tenantId,
            LocalDateTime periodStart,
            LocalDateTime now) {
        if (periodStart == null) {
            return sumActiveGrantedMicro(tenantId, TopupGrantStatus.ACTIVE, now);
        }
        return sumActiveGrantedMicroForPeriod(tenantId, TopupGrantStatus.ACTIVE, periodStart, now);
    }
}

