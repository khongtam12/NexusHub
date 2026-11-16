package iuh.fit.workspaceservice.repository;

import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface TenantRepository extends JpaRepository<Tenant, String>, JpaSpecificationExecutor<Tenant> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Tenant t WHERE t.id = :id")
    Optional<Tenant> findByIdForUpdate(@Param("id") String id);

    List<Tenant> findByIdIn(List<String> ids);

    Optional<Tenant> findByAppId(String appId);

    long countByStatus(TenantStatus status);

    long countByCreatedAtAfter(LocalDateTime from);

    List<Tenant> findByStatusAndDeletedAtLessThanEqual(TenantStatus status, LocalDateTime cutoff);

    @Query("SELECT t FROM Tenant t WHERE t.deleted = false AND NOT EXISTS (SELECT b.id FROM Brand b WHERE b.tenant = t)")
    List<Tenant> findActiveTenantsWithoutBrand();
}
