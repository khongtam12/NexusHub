package iuh.fit.contactservice.repository;

import iuh.fit.contactservice.model.ContactNote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ContactNoteRepository extends JpaRepository<ContactNote, String> {
    List<ContactNote> findByContactIdOrderByCreatedAtDesc(String contactId);
}
