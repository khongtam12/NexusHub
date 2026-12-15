package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.dto.response.TenantInboxResponse;
import iuh.fit.conversationservice.model.TeamInbox;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TeamInboxRepository extends JpaRepository<TeamInbox, String> {
    List<TeamInbox> findByTenantIdAndIsArchivedFalse(String tenantId);
    Optional<TeamInbox> findByTenantIdAndIsDefaultTrue(String tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM TeamInbox i WHERE i.id = :id AND i.tenantId = :tenantId")
    Optional<TeamInbox> findByIdAndTenantIdForUpdate(@Param("id") String id, @Param("tenantId") String tenantId);
    long countByTenantIdAndIsArchivedFalse(String tenantId);

    @Query("SELECT t FROM TeamInbox t WHERE t.tenantId = :tenantId AND t.isArchived = false " +
            "AND (:query IS NULL OR :query = '' OR LOWER(t.name) LIKE LOWER(CONCAT('%', :query, '%')) OR LOWER(t.description) LIKE LOWER(CONCAT('%', :query, '%')))")
    Page<TeamInbox> findByTenantIdAndQueryActive(@Param("tenantId") String tenantId, @Param("query") String query, Pageable pageable);

    @Query("SELECT t FROM TeamInbox t WHERE t.tenantId = :tenantId AND t.isArchived = true " +
            "AND (:query IS NULL OR :query = '' OR LOWER(t.name) LIKE LOWER(CONCAT('%', :query, '%')) OR LOWER(t.description) LIKE LOWER(CONCAT('%', :query, '%')))")
    Page<TeamInbox> findByTenantIdAndQueryArchived(@Param("tenantId") String tenantId, @Param("query") String query, Pageable pageable);

    @Query("SELECT t FROM TeamInbox t WHERE t.tenantId = :tenantId " +
            "AND (:query IS NULL OR :query = '' OR LOWER(t.name) LIKE LOWER(CONCAT('%', :query, '%')) OR LOWER(t.description) LIKE LOWER(CONCAT('%', :query, '%')))")
    Page<TeamInbox> findByTenantIdAndQueryAll(@Param("tenantId") String tenantId, @Param("query") String query, Pageable pageable);

    @Query("SELECT t FROM TeamInbox t WHERE t.tenantId = :tenantId " +
            "AND (:isArchived IS NULL OR t.isArchived = :isArchived) " +
            "AND (:query IS NULL OR :query = '' OR LOWER(t.name) LIKE LOWER(CONCAT('%', :query, '%')) OR LOWER(t.description) LIKE LOWER(CONCAT('%', :query, '%')))")
    Page<TeamInbox> findByTenantIdAndQuery(
            @Param("tenantId") String tenantId,
            @Param("query") String query,
            @Param("isArchived") Boolean isArchived,
            Pageable pageable);

    @Query("SELECT new iuh.fit.conversationservice.dto.response.TenantInboxResponse(" +
            "  t.id, " +
            "  t.name, " +
            "  COALESCE(SUM(c.unreadCount), 0L) " +
            ") " +
            "FROM TeamInbox t " +
            "JOIN t.members m " +
            "LEFT JOIN Conversation c ON c.inbox = t " +
            "WHERE t.isArchived = false AND m.memberId = :memberId " +
            "GROUP BY t.id, t.name")
    List<TenantInboxResponse> findByMemberIdAndIsArchivedFalse(@Param("memberId") String memberId);

    @Query("SELECT new iuh.fit.conversationservice.dto.response.TenantInboxResponse(" +
            "  t.id, " +
            "  t.name, " +
            "  COALESCE(SUM(c.unreadCount), 0L) " +
            ") " +
            "FROM TeamInbox t " +
            "LEFT JOIN Conversation c ON c.inbox = t " +
            "WHERE t.tenantId = :tenantId AND t.isArchived = false " +
            "GROUP BY t.id, t.name " +
            "ORDER BY t.name ASC")
    List<TenantInboxResponse> findActiveInboxesWithUnreadCountByTenantId(@Param("tenantId") String tenantId);

    interface ActiveInboxMemberRow {
        String getInboxId();
        String getInboxName();
        boolean isArchived();
        String getMemberId();
    }

    @Query("SELECT t.id AS inboxId, t.name AS inboxName, t.isArchived AS archived, m.memberId AS memberId " +
            "FROM TeamInbox t " +
            "LEFT JOIN t.members m " +
            "WHERE t.tenantId = :tenantId AND t.isArchived = false")
    List<ActiveInboxMemberRow> findActiveInboxMemberRows(@Param("tenantId") String tenantId);



}
