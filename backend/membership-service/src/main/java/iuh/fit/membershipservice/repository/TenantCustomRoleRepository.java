package iuh.fit.membershipservice.repository;

import iuh.fit.membershipservice.model.TenantCustomRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TenantCustomRoleRepository extends JpaRepository<TenantCustomRole, String> {
    List<TenantCustomRole> findByTenantIdAndDeletedFalse(String tenantId);
    boolean existsByTenantIdAndNameAndDeletedFalse(String tenantId, String name);
    @Query("SELECT r FROM TenantCustomRole r WHERE (r.tenantId = :tenantId OR r.tenantId IS NULL) AND r.deleted = false")
    List<TenantCustomRole> findAllRolesForTenant(@Param("tenantId") String tenantId);

}
