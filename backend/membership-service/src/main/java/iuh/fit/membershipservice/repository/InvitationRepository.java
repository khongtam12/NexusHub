package iuh.fit.membershipservice.repository;

import iuh.fit.membershipservice.model.TenantInvitation;
import iuh.fit.membershipservice.model.TenantInvitationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InvitationRepository extends JpaRepository<TenantInvitation, String> {
    Optional<TenantInvitation> findByTokenHash(String tokenHash);
    List<TenantInvitation> findByTenantIdAndStatus(String tenantId, TenantInvitationStatus status);
}
