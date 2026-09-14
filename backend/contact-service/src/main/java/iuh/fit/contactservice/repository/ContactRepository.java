package iuh.fit.contactservice.repository;

import iuh.fit.contactservice.model.ChannelType;
import iuh.fit.contactservice.model.Contact;
import iuh.fit.contactservice.model.ContactStatus;
import iuh.fit.contactservice.model.ContactType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ContactRepository extends JpaRepository<Contact, String> {
    @Query("SELECT c FROM Contact c LEFT JOIN FETCH c.company WHERE c.id IN :ids")
    List<Contact> findByIdIn(@Param("ids") List<String> ids);

    Contact findByTenantIdAndId(String tenantId, String id);

    Optional<Contact> findFirstByTenantIdAndEmailAndIdNot(String tenantId, String email, String id);

    Optional<Contact> findFirstByTenantIdAndEmail(String tenantId, String email);

    Optional<Contact> findFirstByTenantIdAndPhone(String tenantId, String phone);

    @Query("SELECT c FROM Contact c JOIN c.channels cc WHERE c.tenantId = :tenantId AND cc.channelType = :channelType AND cc.externalUserId = :externalUserId")
    Optional<Contact> findByTenantAndChannelUser(
            @Param("tenantId") String tenantId,
            @Param("channelType") ChannelType channelType,
            @Param("externalUserId") String externalUserId
    );


    @Query("SELECT c FROM Contact c JOIN c.channels cc WHERE c.tenantId = :tenantId  AND cc.externalUserId = :externalUserId")
    Optional<Contact> findByTenantAndlUser(
            @Param("tenantId") String tenantId,
            @Param("externalUserId") String externalUserId
    );

    @Query("SELECT c FROM Contact c LEFT JOIN FETCH c.company WHERE c.tenantId = :tenantId "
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

    @Modifying
    @Query(value = "UPDATE contacts SET custom_attributes = custom_attributes - :key "
            + "WHERE tenant_id = :tenantId AND jsonb_exists(custom_attributes, :key)", nativeQuery = true)
    int removeCustomAttributeKey(@Param("tenantId") String tenantId, @Param("key") String key);

    @Modifying
    @Query("UPDATE Contact c SET c.status = :status WHERE c.tenantId = :tenantId AND c.id IN :ids")
    int bulkUpdateStatus(@Param("tenantId") String tenantId, @Param("ids") List<String> ids, @Param("status") ContactStatus status);

    @Modifying
    @Query("UPDATE Contact c SET c.emailSubscribed = :subscribed WHERE c.tenantId = :tenantId AND c.id IN :ids")
    int bulkUpdateSubscription(@Param("tenantId") String tenantId, @Param("ids") List<String> ids, @Param("subscribed") boolean subscribed);

    interface CompanyContactCount {
        String getCompanyId();
        Long getCount();
    }

    @Query("SELECT c.company.id AS companyId, COUNT(c) AS count FROM Contact c "
            + "WHERE c.company.id IN :companyIds GROUP BY c.company.id")
    List<CompanyContactCount> countByCompanyIdIn(@Param("companyIds") List<String> companyIds);
}
