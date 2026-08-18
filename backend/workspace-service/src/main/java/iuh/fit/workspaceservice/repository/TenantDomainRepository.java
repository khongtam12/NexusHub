package iuh.fit.workspaceservice.repository;

import iuh.fit.workspaceservice.model.TenantDomain;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface TenantDomainRepository extends JpaRepository<TenantDomain, String> {
    boolean existsByDomain(String domain);
    Optional<TenantDomain> findByDomain(String domain);
}
