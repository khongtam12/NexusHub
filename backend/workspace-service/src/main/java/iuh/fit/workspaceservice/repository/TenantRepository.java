package iuh.fit.workspaceservice.repository;

import iuh.fit.workspaceservice.model.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TenantRepository extends JpaRepository<Tenant,String> {
    List<Tenant> findByIdIn(List<String> ids);
}
