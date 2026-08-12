package iuh.fit.contactservice.service;

import iuh.fit.contactservice.dto.request.CreateGuestContactRequest;
import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.mapper.ContactMapper;
import iuh.fit.contactservice.model.*;
import iuh.fit.contactservice.repository.ChannelRepository;
import iuh.fit.contactservice.repository.ContactRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Service
public class ContactService {
    private final ContactRepository contactRepository;
    private final ContactMapper contactMapper;
    private final ChannelRepository channelRepository;

    public ContactService(ContactRepository contactRepository, ContactMapper contactMapper,
            ChannelRepository channelRepository) {
        this.contactRepository = contactRepository;
        this.contactMapper = contactMapper;
        this.channelRepository = channelRepository;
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

    @Transactional
    public String getOrCreateGuestContact(CreateGuestContactRequest request) {
        ChannelType targetChannelType = ChannelType.WEB_WIDGET;
        if (request.getChannelType() != null && !request.getChannelType().isBlank()) {
            try {
                targetChannelType = ChannelType.valueOf(request.getChannelType().toUpperCase());
            } catch (Exception ignored) {
            }
        }

        Optional<Contact> existing = contactRepository.findByTenantAndChannelUser(
                request.getTenantId(),
                targetChannelType,
                request.getGuestId());
        if (existing.isPresent()) {
            Contact contact = existing.get();
            String newName = request.getName();
            if (newName != null && !newName.isBlank()
                    && !"Khách hàng vãng lai".equalsIgnoreCase(newName)
                    && !"Khách vãng lai".equalsIgnoreCase(newName)) {

                if ("Khách hàng vãng lai".equalsIgnoreCase(contact.getName())
                        || "Khách vãng lai".equalsIgnoreCase(contact.getName())
                        || newName.equalsIgnoreCase(contact.getName())) {
                    contact.setName(newName);
                    contactRepository.save(contact);
                    System.out.println(" [contact-service] Đã tự động cập nhật tên Contact thành: " + newName);

                }
            }

            return contact.getId();
        }
        Contact newContact = Contact.builder()
                .tenantId(request.getTenantId())
                .name(request.getName() != null ? request.getName() : "Khách hàng vãng lai")
                .type(ContactType.GUEST)
                .status(ContactStatus.ACTIVE)
                .build();
        ContactChannel channelMapping = ContactChannel.builder()
                .channelType(targetChannelType)
                .externalUserId(request.getGuestId())
                .contact(newContact)
                .build();
        newContact.getChannels().add(channelMapping);
        Contact savedContact = contactRepository.save(newContact);
        channelRepository.save(channelMapping);
        System.out.println("saved contact: " + savedContact.getId());
        return savedContact.getId();

    }
}
