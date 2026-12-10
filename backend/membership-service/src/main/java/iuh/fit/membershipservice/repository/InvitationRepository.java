package iuh.fit.membershipservice.repository;

import iuh.fit.membershipservice.model.TenantInvitation;
import iuh.fit.membershipservice.model.TenantInvitationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InvitationRepository extends JpaRepository<TenantInvitation, String> {
    Optional<TenantInvitation> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select invitation from TenantInvitation invitation where invitation.tokenHash = :tokenHash")
    Optional<TenantInvitation> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    List<TenantInvitation> findByTenantIdAndStatus(String tenantId, TenantInvitationStatus status);
}
