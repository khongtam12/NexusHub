package iuh.fit.contactservice.repository;

import iuh.fit.contactservice.model.ChannelType;
import iuh.fit.contactservice.model.Contact;
import iuh.fit.contactservice.model.ContactStatus;
import iuh.fit.contactservice.model.ContactType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ContactRepository extends JpaRepository<Contact, String> {
    List<Contact> findByIdIn(List<String> ids);

    Contact findByTenantIdAndId(String tenantId, String id);

    Optional<Contact> findFirstByTenantIdAndEmailAndIdNot(String tenantId, String email, String id);

    @Query("SELECT c FROM Contact c JOIN c.channels cc WHERE c.tenantId = :tenantId AND cc.channelType = :channelType AND cc.externalUserId = :externalUserId")
    Optional<Contact> findByTenantAndChannelUser(
            @Param("tenantId") String tenantId,
            @Param("channelType") ChannelType channelType,
            @Param("externalUserId") String externalUserId
    );

    @Query("SELECT c FROM Contact c WHERE c.tenantId = :tenantId "
            + "AND (:status IS NULL OR c.status = :status) "
            + "AND (:type IS NULL OR c.type = :type) "
            + "AND (:q IS NULL "
            + "     OR LOWER(c.name) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%')) "
            + "     OR LOWER(c.email) LIKE LOWER(CONCAT('%', CAST(:q AS string), '%')) "
            + "     OR c.phone LIKE CONCAT('%', CAST(:q AS string), '%'))")
    Page<Contact> search(
            @Param("tenantId") String tenantId,
            @Param("status") ContactStatus status,
            @Param("type") ContactType type,
            @Param("q") String q,
            Pageable pageable
    );
}
