package iuh.fit.contactservice.repository;

import iuh.fit.contactservice.model.Contact;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ContactRepository extends JpaRepository<Contact, String> {
    List<Contact> findByIdIn(List<String> ids);
}
