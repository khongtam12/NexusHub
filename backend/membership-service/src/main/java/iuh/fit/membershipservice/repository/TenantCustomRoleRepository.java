package iuh.fit.membershipservice.repository;

import iuh.fit.membershipservice.model.TenantCustomRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TenantCustomRoleRepository extends JpaRepository<TenantCustomRole, String> {
    List<TenantCustomRole> findByTenantIdAndDeletedFalse(String tenantId);
    boolean existsByTenantIdAndNameAndDeletedFalse(String tenantId, String name);
    boolean existsByTenantIdAndNameIgnoreCaseAndDeletedFalse(String tenantId, String name);
    boolean existsByTenantIdAndNameIgnoreCaseAndIdNotAndDeletedFalse(String tenantId, String name, String id);
    @Query("SELECT r FROM TenantCustomRole r WHERE (r.tenantId = :tenantId OR r.tenantId IS NULL) AND r.deleted = false")
    List<TenantCustomRole> findAllRolesForTenant(@Param("tenantId") String tenantId);

    @Modifying
    @Query(value = "INSERT INTO tenant_custom_role (id, name, deleted, is_system, created_at) "
            + "VALUES (:id, :name, false, true, CURRENT_TIMESTAMP) ON CONFLICT (id) DO NOTHING", nativeQuery = true)
    void insertSystemRoleIfMissing(@Param("id") String id, @Param("name") String name);

}
