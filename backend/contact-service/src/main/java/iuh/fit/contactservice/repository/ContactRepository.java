package iuh.fit.contactservice.repository;

import iuh.fit.contactservice.model.ChannelType;
import iuh.fit.contactservice.model.Contact;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ContactRepository extends JpaRepository<Contact, String> {
    List<Contact> findByIdIn(List<String> ids);

    Contact findByTenantIdAndId(String tenantId, String id);
    @Query("SELECT c FROM Contact c JOIN c.channels cc WHERE c.tenantId = :tenantId AND cc.channelType = :channelType AND cc.externalUserId = :externalUserId")
    Optional<Contact> findByTenantAndChannelUser(
            @Param("tenantId") String tenantId,
            @Param("channelType") ChannelType channelType,
            @Param("externalUserId") String externalUserId
    );
}
