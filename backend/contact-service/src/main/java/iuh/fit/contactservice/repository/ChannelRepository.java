package iuh.fit.contactservice.repository;

import iuh.fit.contactservice.model.ContactChannel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChannelRepository extends JpaRepository<ContactChannel, String> {
    List<ContactChannel> findByContactId(String contactId);

    List<ContactChannel> findByContactIdIn(List<String> contactIds);
}
