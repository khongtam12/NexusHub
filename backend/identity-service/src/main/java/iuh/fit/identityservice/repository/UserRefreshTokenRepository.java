package iuh.fit.identityservice.repository;

import iuh.fit.identityservice.model.UserRefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserRefreshTokenRepository extends JpaRepository<UserRefreshToken, String> {

    Optional<UserRefreshToken> findByJti(String jti);

    boolean existsByJti(String jti);

    List<UserRefreshToken> findByUser_IdAndRevokedAtIsNullAndExpiresAtAfter(String userId, LocalDateTime now);

    @Modifying
    @Query("UPDATE UserRefreshToken t SET t.revokedAt = CURRENT_TIMESTAMP WHERE t.user.id = :userId AND t.revokedAt IS NULL")
    void revokeAllByUserId(String userId);
}
