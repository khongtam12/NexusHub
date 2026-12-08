package iuh.fit.contactservice.repository;

import iuh.fit.contactservice.model.ChannelType;
import iuh.fit.contactservice.model.Contact;
import iuh.fit.contactservice.model.ContactStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ContactRepository extends JpaRepository<Contact, String>, JpaSpecificationExecutor<Contact> {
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
