package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.SlaPolicy;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SlaPolicyRepository extends JpaRepository<SlaPolicy, String> {

    @EntityGraph(attributePaths = "inboxes")
    @Query("select p from SlaPolicy p where p.tenantId = :tenantId order by p.defaultPolicy desc, lower(p.name) asc")
    List<SlaPolicy> findAllForTenant(@Param("tenantId") String tenantId);

    @EntityGraph(attributePaths = "inboxes")
    Optional<SlaPolicy> findByIdAndTenantId(String id, String tenantId);

    /** Policy đang bật gắn riêng cho team inbox. */
    @Query("""
            select p from SlaPolicy p join p.inboxes i
            where p.tenantId = :tenantId and i.id = :inboxId and p.active = true
            """)
    List<SlaPolicy> findActiveForInbox(@Param("tenantId") String tenantId, @Param("inboxId") String inboxId);

    Optional<SlaPolicy> findFirstByTenantIdAndDefaultPolicyTrueAndActiveTrue(String tenantId);

    List<SlaPolicy> findByTenantIdAndDefaultPolicyTrue(String tenantId);

    @Query("""
            select count(p) > 0 from SlaPolicy p
            where p.tenantId = :tenantId and lower(p.name) = lower(:name)
              and (:excludeId is null or p.id <> :excludeId)
            """)
    boolean existsDuplicateName(@Param("tenantId") String tenantId,
                                @Param("name") String name,
                                @Param("excludeId") String excludeId);

    /** Team inbox nào trong danh sách đã thuộc policy khác. */
    @Query("""
            select distinct i.id from SlaPolicy p join p.inboxes i
            where p.tenantId = :tenantId and i.id in :inboxIds
              and (:excludeId is null or p.id <> :excludeId)
            """)
    List<String> findInboxesTakenByOtherPolicies(@Param("tenantId") String tenantId,
                                                 @Param("inboxIds") Collection<String> inboxIds,
                                                 @Param("excludeId") String excludeId);
}
