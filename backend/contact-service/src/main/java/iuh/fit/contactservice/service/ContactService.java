package iuh.fit.contactservice.service;

import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.mapper.ContactMapper;
import iuh.fit.contactservice.model.Contact;
import iuh.fit.contactservice.repository.ContactRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;

@Service
public class ContactService {
    private final ContactRepository contactRepository;
    private final ContactMapper contactMapper;

    public ContactService(ContactRepository contactRepository, ContactMapper contactMapper) {
        this.contactRepository = contactRepository;
        this.contactMapper = contactMapper;
    }

    @Transactional(readOnly = true)
    public ContactResponse getContactById(String id) {
        Contact contact = contactRepository.findById(id).orElse(null);
        return contact == null ? null : contactMapper.toContactResponse(contact);
    }

    @Transactional(readOnly = true)
    public List<ContactResponse> getContactsByIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }

        return contactRepository.findByIdIn(ids.stream().toList()).stream()
                .map(contactMapper::toContactResponse)
                .toList();
    }
}
