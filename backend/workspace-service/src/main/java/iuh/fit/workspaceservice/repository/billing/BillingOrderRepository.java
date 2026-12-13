package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.BillingCycle;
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

  interface OrderValueAggregate {
    long getOrderCount();
    Long getSubtotalMinor();
    Long getDiscountMinor();
    Long getTaxMinor();
    Long getTotalMinor();
  }

  interface PlanRevenueAggregate {
    String getPlanCode();
    String getPlanName();
    long getOrderCount();
    Long getTotalMinor();
  }

  interface CycleRevenueAggregate {
    BillingCycle getBillingCycle();
    long getOrderCount();
    Long getTotalMinor();
  }

  interface ReviewOrderAggregate {
    long getOrderCount();
    Long getTotalMinor();
  }

  @Query("""
      select count(o) as orderCount,
             coalesce(sum(o.subtotalMinor), 0) as subtotalMinor,
             coalesce(sum(o.discountMinor), 0) as discountMinor,
             coalesce(sum(o.taxMinor), 0) as taxMinor,
             coalesce(sum(o.totalMinor), 0) as totalMinor
        from BillingOrder o
       where o.status = iuh.fit.workspaceservice.model.billing.BillingOrderStatus.PAID
         and o.paidAt is not null
         and o.fulfilledAt is not null
         and upper(o.currency) = :currency
         and exists (
             select 1 from PaymentTransaction tx
              where tx.billingOrder = o
                and tx.status = iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus.SUCCEEDED
                and tx.provider <> iuh.fit.workspaceservice.model.billing.PaymentProviderType.MOCK
                and (:includeSandbox = true or tx.providerSandbox = false)
         )
      """)
  OrderValueAggregate summarizePaidFulfilled(
      @Param("currency") String currency,
      @Param("includeSandbox") boolean includeSandbox);

  @Query("""
      select count(o) as orderCount,
             coalesce(sum(o.subtotalMinor), 0) as subtotalMinor,
             coalesce(sum(o.discountMinor), 0) as discountMinor,
             coalesce(sum(o.taxMinor), 0) as taxMinor,
             coalesce(sum(o.totalMinor), 0) as totalMinor
        from BillingOrder o
       where o.status = iuh.fit.workspaceservice.model.billing.BillingOrderStatus.PAID
         and o.paidAt is not null
         and o.fulfilledAt is not null
         and o.paidAt >= :startUtc
         and o.paidAt < :endUtc
         and upper(o.currency) = :currency
         and exists (
             select 1 from PaymentTransaction tx
              where tx.billingOrder = o
                and tx.status = iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus.SUCCEEDED
                and tx.provider <> iuh.fit.workspaceservice.model.billing.PaymentProviderType.MOCK
                and (:includeSandbox = true or tx.providerSandbox = false)
         )
      """)
  OrderValueAggregate summarizePaidFulfilledInRange(
      @Param("currency") String currency,
      @Param("includeSandbox") boolean includeSandbox,
      @Param("startUtc") LocalDateTime startUtc,
      @Param("endUtc") LocalDateTime endUtc);

  @Query("""
      select o.planCodeSnapshot as planCode,
             max(o.planNameSnapshot) as planName,
             count(o) as orderCount,
             coalesce(sum(o.totalMinor), 0) as totalMinor
        from BillingOrder o
       where o.status = iuh.fit.workspaceservice.model.billing.BillingOrderStatus.PAID
         and o.paidAt is not null
         and o.fulfilledAt is not null
         and upper(o.currency) = :currency
         and exists (
             select 1 from PaymentTransaction tx
              where tx.billingOrder = o
                and tx.status = iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus.SUCCEEDED
                and tx.provider <> iuh.fit.workspaceservice.model.billing.PaymentProviderType.MOCK
                and (:includeSandbox = true or tx.providerSandbox = false)
         )
       group by o.planCodeSnapshot
       order by coalesce(sum(o.totalMinor), 0) desc, o.planCodeSnapshot asc
      """)
  List<PlanRevenueAggregate> summarizePaidFulfilledByPlan(
      @Param("currency") String currency,
      @Param("includeSandbox") boolean includeSandbox);

  @Query("""
      select o.billingCycle as billingCycle,
             count(o) as orderCount,
             coalesce(sum(o.totalMinor), 0) as totalMinor
        from BillingOrder o
       where o.status = iuh.fit.workspaceservice.model.billing.BillingOrderStatus.PAID
         and o.paidAt is not null
         and o.fulfilledAt is not null
         and upper(o.currency) = :currency
         and exists (
             select 1 from PaymentTransaction tx
              where tx.billingOrder = o
                and tx.status = iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus.SUCCEEDED
                and tx.provider <> iuh.fit.workspaceservice.model.billing.PaymentProviderType.MOCK
                and (:includeSandbox = true or tx.providerSandbox = false)
         )
       group by o.billingCycle
       order by o.billingCycle asc
      """)
  List<CycleRevenueAggregate> summarizePaidFulfilledByCycle(
      @Param("currency") String currency,
      @Param("includeSandbox") boolean includeSandbox);

  @Query("""
      select count(o) as orderCount,
             coalesce(sum(o.totalMinor), 0) as totalMinor
        from BillingOrder o
       where o.status = :status
         and o.paidAt is not null
         and o.fulfilledAt is null
         and upper(o.currency) = :currency
         and exists (
             select 1 from PaymentTransaction tx
              where tx.billingOrder = o
                and tx.status = iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus.SUCCEEDED
                and tx.provider <> iuh.fit.workspaceservice.model.billing.PaymentProviderType.MOCK
                and (:includeSandbox = true or tx.providerSandbox = false)
         )
      """)
  ReviewOrderAggregate summarizeUnfulfilledPaidByStatus(
      @Param("status") BillingOrderStatus status,
      @Param("currency") String currency,
      @Param("includeSandbox") boolean includeSandbox);

  @Query("""
      select count(o)
        from BillingOrder o
       where o.status = iuh.fit.workspaceservice.model.billing.BillingOrderStatus.PENDING_PAYMENT
         and upper(o.currency) = :currency
         and o.expiresAt > :nowUtc
         and exists (
             select 1 from PaymentTransaction tx
              where tx.billingOrder = o
                and tx.status in (
                    iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus.CREATED,
                    iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus.PENDING
                )
                and tx.provider <> iuh.fit.workspaceservice.model.billing.PaymentProviderType.MOCK
                and (:includeSandbox = true or tx.providerSandbox = false)
         )
      """)
  long countActivePendingPayment(
      @Param("currency") String currency,
      @Param("includeSandbox") boolean includeSandbox,
      @Param("nowUtc") LocalDateTime nowUtc);

  @Query("""
      select count(o)
        from BillingOrder o
       where o.status = iuh.fit.workspaceservice.model.billing.BillingOrderStatus.REFUNDED
         and upper(o.currency) = :currency
         and exists (
             select 1 from PaymentTransaction tx
              where tx.billingOrder = o
                and tx.status = iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus.SUCCEEDED
                and tx.provider <> iuh.fit.workspaceservice.model.billing.PaymentProviderType.MOCK
                and (:includeSandbox = true or tx.providerSandbox = false)
         )
      """)
  long countRecordedRefunds(
      @Param("currency") String currency,
      @Param("includeSandbox") boolean includeSandbox);
}
