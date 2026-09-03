package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.GithubConnection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface GithubConnectionRepository extends JpaRepository<GithubConnection, String> {
    Optional<GithubConnection> findByTenantId(String tenantId);

    void deleteByTenantId(String tenantId);
}
