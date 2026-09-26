package iuh.fit.workspaceservice.repository;

import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface TenantRepository extends JpaRepository<Tenant,String>, JpaSpecificationExecutor<Tenant> {
    List<Tenant> findByIdIn(List<String> ids);

    Optional<Tenant> findByAppId(String appId);

    long countByStatus(TenantStatus status);

    long countByCreatedAtAfter(LocalDateTime from);

    /** Dùng bởi TenantPurgeScheduler — tenant đã quá cửa sổ khôi phục (Phase 5). */
    List<Tenant> findByStatusAndDeletedAtLessThanEqual(TenantStatus status, LocalDateTime cutoff);
}
