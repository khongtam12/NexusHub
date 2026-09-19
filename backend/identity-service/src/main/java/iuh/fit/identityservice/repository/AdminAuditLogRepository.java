package iuh.fit.identityservice.repository;

import iuh.fit.identityservice.model.AdminAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

@Repository
public interface AdminAuditLogRepository
        extends JpaRepository<AdminAuditLog, String>, JpaSpecificationExecutor<AdminAuditLog> {
}
