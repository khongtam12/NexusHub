package iuh.fit.identityservice.repository;

import iuh.fit.identityservice.model.SystemAnnouncement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface SystemAnnouncementRepository extends JpaRepository<SystemAnnouncement, String> {

    List<SystemAnnouncement> findAllByOrderByCreatedAtDesc();

    @Query("SELECT a FROM SystemAnnouncement a WHERE a.active = true " +
           "AND (a.startsAt IS NULL OR a.startsAt <= :now) " +
           "AND (a.endsAt IS NULL OR a.endsAt >= :now) " +
           "ORDER BY a.createdAt DESC")
    List<SystemAnnouncement> findActiveAnnouncements(LocalDateTime now);
}

