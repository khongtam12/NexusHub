package iuh.fit.workspaceservice.repository;

import aj.org.objectweb.asm.commons.Remapper;
import iuh.fit.workspaceservice.model.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TenantRepository extends JpaRepository<Tenant,String> {
    List<Tenant> findByIdIn(List<String> ids);

    Optional<Tenant> findByAppId(String appId);
}
