package iuh.fit.membershipservice.repository;

import iuh.fit.membershipservice.model.WorkspaceOwnerEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface WorkspaceOwnerEventRepository extends JpaRepository<WorkspaceOwnerEvent, String> {
    List<WorkspaceOwnerEvent> findTop50ByTenantIdOrderByCreatedAtDesc(String tenantId);
}
