package iuh.fit.workspaceservice.repository;

import iuh.fit.workspaceservice.model.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TenantRepository extends JpaRepository<Tenant,String> {
    @Query("select max(t.id) From Tenant t")
    Optional<String> findMaxTenantId();

    List<Tenant> findByIdIn(List<String> ids);
}
