package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.BillingOrder;
import iuh.fit.workspaceservice.model.billing.BillingOrderStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Collection;
import java.util.Optional;

public interface BillingOrderRepository extends JpaRepository<BillingOrder, String> {
  @EntityGraph(attributePaths = { "targetPlanVersion", "targetPlanVersion.plan", "planPrice" })
  Optional<BillingOrder> findByTenantIdAndIdempotencyKey(String tenantId, String idempotencyKey);

  @EntityGraph(attributePaths = { "targetPlanVersion", "targetPlanVersion.plan", "planPrice" })
  Optional<BillingOrder> findByIdAndTenantId(String id, String tenantId);

  @EntityGraph(attributePaths = { "targetPlanVersion", "targetPlanVersion.plan", "planPrice" })
  List<BillingOrder> findTop50ByTenantIdOrderByCreatedAtDesc(String tenantId);

  List<BillingOrder> findTop100ByStatusAndExpiresAtBeforeOrderByExpiresAtAsc(
      BillingOrderStatus status,
      LocalDateTime expiresAt);

  @EntityGraph(attributePaths = { "targetPlanVersion", "targetPlanVersion.plan", "planPrice" })
  Optional<BillingOrder> findFirstByTenantIdAndStatusInOrderByCreatedAtDesc(
      String tenantId,
      Collection<BillingOrderStatus> statuses);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select o from BillingOrder o join fetch o.tenantSubscription s join fetch o.targetPlanVersion pv join fetch pv.plan where o.orderNumber = :orderNumber")
  Optional<BillingOrder> findByOrderNumberForUpdate(@Param("orderNumber") String orderNumber);

  List<BillingOrder> findTop100ByStatusAndUpdatedAtBeforeOrderByUpdatedAtAsc(
      BillingOrderStatus status,
      LocalDateTime updatedAt);

  @Query("""
      select o from BillingOrder o
       where o.status = :status
         and o.updatedAt < :updatedAt
         and o.tenantSubscription.status <> iuh.fit.workspaceservice.model.billing.SubscriptionStatus.SUSPENDED
       order by o.updatedAt asc
      """)
  List<BillingOrder> findStaleRecoverableOrders(
      @Param("status") BillingOrderStatus status,
      @Param("updatedAt") LocalDateTime updatedAt,
      Pageable pageable);

  Optional<BillingOrder> findFirstByTenantIdAndStatusOrderByCreatedAtAsc(
      String tenantId,
      BillingOrderStatus status);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select o from BillingOrder o join fetch o.tenantSubscription s join fetch o.targetPlanVersion pv join fetch pv.plan where o.id = :id")
  Optional<BillingOrder> findByIdForUpdate(@Param("id") String id);

  @Query("""
      select count(o) > 0
        from BillingOrder o
       where o.tenant.id = :tenantId
         and o.status = iuh.fit.workspaceservice.model.billing.BillingOrderStatus.NEEDS_REVIEW
         and o.paidAt is not null
         and o.fulfilledAt is null
         and exists (
             select 1 from PaymentTransaction tx
              where tx.billingOrder = o
                and tx.status = iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus.SUCCEEDED
         )
      """)
  boolean existsUnfulfilledPaidReviewOrder(@Param("tenantId") String tenantId);
}
