package iuh.fit.membershipservice.repository;

import iuh.fit.membershipservice.model.TenantInvitation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface InvitationRepository extends JpaRepository<TenantInvitation, String> {
    Optional<TenantInvitation> findByTokenHash(String tokenHash);
}
