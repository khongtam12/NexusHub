package iuh.fit.contactservice.repository;

import iuh.fit.contactservice.model.ContactChannel;
import org.springframework.data.jpa.repository.JpaRepository;



public interface ChannelRepository extends JpaRepository<ContactChannel, String> {
}
