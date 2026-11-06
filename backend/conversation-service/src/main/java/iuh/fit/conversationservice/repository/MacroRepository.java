package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.Macro;
import iuh.fit.conversationservice.model.MacroVisibility;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface MacroRepository extends JpaRepository<Macro, String> {

    /** Toàn bộ macro shared và macro personal của một người trong tenant. */
    @EntityGraph(attributePaths = "inboxIds")
    @Query("""
            select m from Macro m
            where m.tenantId = :tenantId
              and (m.visibility = iuh.fit.conversationservice.model.MacroVisibility.SHARED
                   or (m.visibility = iuh.fit.conversationservice.model.MacroVisibility.PERSONAL
                       and m.ownerId = :userId))
            order by lower(m.name) asc
            """)
    List<Macro> findAccessible(@Param("tenantId") String tenantId, @Param("userId") String userId);

    @EntityGraph(attributePaths = "inboxIds")
    Optional<Macro> findByIdAndTenantId(String id, String tenantId);

    @Query("""
            select count(m) > 0 from Macro m
            where m.tenantId = :tenantId
              and m.visibility = :visibility
              and ((:ownerId is null and m.ownerId is null) or m.ownerId = :ownerId)
              and lower(m.name) = lower(:name)
              and (:excludeId is null or m.id <> :excludeId)
            """)
    boolean existsDuplicateName(@Param("tenantId") String tenantId,
                                @Param("visibility") MacroVisibility visibility,
                                @Param("ownerId") String ownerId,
                                @Param("name") String name,
                                @Param("excludeId") String excludeId);

    @Modifying
    @Query("""
            update Macro m
            set m.usageCount = m.usageCount + 1, m.lastUsedAt = :usedAt
            where m.id = :id
            """)
    int incrementUsage(@Param("id") String id, @Param("usedAt") LocalDateTime usedAt);
}
