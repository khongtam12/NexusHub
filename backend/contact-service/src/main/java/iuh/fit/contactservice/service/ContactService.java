package iuh.fit.contactservice.service;

import iuh.fit.contactservice.dto.request.CreateContactNoteRequest;
import iuh.fit.contactservice.dto.request.CreateGuestContactRequest;
import iuh.fit.contactservice.dto.request.IdentifyContactRequest;
import iuh.fit.contactservice.dto.request.UpdateContactRequest;
import iuh.fit.contactservice.dto.response.ContactChannelResponse;
import iuh.fit.contactservice.dto.response.ContactNoteResponse;
import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.event.ContactMergedEvent;
import iuh.fit.contactservice.mapper.ContactMapper;
import iuh.fit.contactservice.model.*;
import iuh.fit.contactservice.repository.ChannelRepository;
import iuh.fit.contactservice.repository.ContactNoteRepository;
import iuh.fit.contactservice.repository.ContactRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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
    private final ContactNoteRepository contactNoteRepository;
    private final ApplicationEventPublisher eventPublisher;

    public ContactService(ContactRepository contactRepository, ContactMapper contactMapper,
            ChannelRepository channelRepository, ContactNoteRepository contactNoteRepository,
            ApplicationEventPublisher eventPublisher) {
        this.contactRepository = contactRepository;
        this.contactMapper = contactMapper;
        this.channelRepository = channelRepository;
        this.contactNoteRepository = contactNoteRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public ContactResponse getContactById(String id, String tenantId) {
        Contact contact = contactRepository.findByTenantIdAndId(tenantId, id);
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

    @Transactional(readOnly = true)
    public Page<ContactResponse> searchContacts(String tenantId, ContactStatus status, ContactType type, String q, Pageable pageable) {
        String normalizedQuery = (q == null || q.isBlank()) ? null : q.trim();
        return contactRepository.search(tenantId, status, type, normalizedQuery, pageable)
                .map(contactMapper::toContactResponse);
    }

    @Transactional(readOnly = true)
    public List<ContactChannelResponse> getContactChannels(String contactId) {
        return channelRepository.findByContactId(contactId).stream()
                .map(contactMapper::toContactChannelResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ContactResponse lookupContactByChannel(String tenantId, ChannelType channelType, String externalUserId) {
        return contactRepository.findByTenantAndChannelUser(tenantId, channelType, externalUserId)
                .map(contactMapper::toContactResponse)
                .orElse(null);
    }

    @Transactional
    public ContactResponse updateContact(String id, UpdateContactRequest request) {
        Contact contact = contactRepository.findById(id).orElse(null);
        if (contact == null) {
            return null;
        }
        if (request.getName() != null) contact.setName(request.getName());
        if (request.getEmail() != null) contact.setEmail(request.getEmail());
        if (request.getPhone() != null) contact.setPhone(request.getPhone());
        if (request.getAvatarUrl() != null) contact.setAvatarUrl(request.getAvatarUrl());
        if (request.getCompany() != null) contact.setCompany(request.getCompany());
        return contactMapper.toContactResponse(contactRepository.save(contact));
    }

    @Transactional
    public ContactNoteResponse addContactNote(String contactId, CreateContactNoteRequest request) {
        Contact contact = contactRepository.findById(contactId).orElse(null);
        if (contact == null) {
            return null;
        }
        ContactNote note = ContactNote.builder()
                .authorId(request.getAuthorId())
                .content(request.getContent())
                .contact(contact)
                .build();
        return contactMapper.toContactNoteResponse(contactNoteRepository.save(note));
    }

    @Transactional(readOnly = true)
    public List<ContactNoteResponse> getContactNotes(String contactId) {
        return contactNoteRepository.findByContactIdOrderByCreatedAtDesc(contactId).stream()
                .map(contactMapper::toContactNoteResponse)
                .toList();
    }

    @Transactional
    public ContactResponse identifyContact(String id, IdentifyContactRequest request) {
        Contact contact = contactRepository.findById(id).orElse(null);
        if (contact == null) {
            return null;
        }

        String email = request.getEmail();
        if (email != null && !email.isBlank()) {
            Contact existingOwner = contactRepository
                    .findFirstByTenantIdAndEmailAndIdNot(contact.getTenantId(), email, contact.getId())
                    .orElse(null);
            if (existingOwner != null) {
                applyIdentifyFields(existingOwner, request);
                if (existingOwner.getType() == ContactType.GUEST) {
                    existingOwner.setType(ContactType.IDENTIFIED);
                }
                mergeIntoPrimary(contact, existingOwner);
                return contactMapper.toContactResponse(contactRepository.save(existingOwner));
            }
        }

        applyIdentifyFields(contact, request);
        boolean hasIdentifyingTrait = (request.getEmail() != null && !request.getEmail().isBlank())
                || (request.getPhone() != null && !request.getPhone().isBlank());
        if (hasIdentifyingTrait && contact.getType() == ContactType.GUEST) {
            contact.setType(ContactType.IDENTIFIED);
        }
        return contactMapper.toContactResponse(contactRepository.save(contact));
    }

    private void applyIdentifyFields(Contact contact, IdentifyContactRequest request) {
        if (request.getName() != null && !request.getName().isBlank()) {
            contact.setName(request.getName());
        }
        if (request.getEmail() != null && !request.getEmail().isBlank()) {
            contact.setEmail(request.getEmail());
        }
        if (request.getPhone() != null && !request.getPhone().isBlank()) {
            contact.setPhone(request.getPhone());
        }
    }

    /**
     * Chuyển toàn bộ ContactChannel của contact trùng lặp sang contact gốc (primary),
     * rồi đánh dấu contact trùng lặp là MERGED. Cập nhật FK trực tiếp qua repository
     * thay vì thao tác trên collection Contact.channels để tránh Hibernate hiểu nhầm
     * là orphan removal (xoá nhầm channel) khi reparent entity có orphanRemoval=true.
     */
    private void mergeIntoPrimary(Contact duplicate, Contact primary) {
        List<ContactChannel> duplicateChannels = channelRepository.findByContactId(duplicate.getId());
        for (ContactChannel channel : duplicateChannels) {
            channel.setContact(primary);
            channelRepository.save(channel);
        }
        duplicate.setStatus(ContactStatus.MERGED);
        contactRepository.save(duplicate);

        eventPublisher.publishEvent(ContactMergedEvent.builder()
                .tenantId(duplicate.getTenantId())
                .oldContactId(duplicate.getId())
                .newContactId(primary.getId())
                .build());
    }

    @Transactional
    public boolean deleteContact(String id) {
        if (!contactRepository.existsById(id)) {
            return false;
        }
        contactRepository.deleteById(id);
        return true;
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
