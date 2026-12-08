package iuh.fit.contactservice.service;

import feign.FeignException;
import iuh.fit.contactservice.client.TaxonomyServiceClient;
import iuh.fit.contactservice.dto.request.AssignTagRequest;
import iuh.fit.contactservice.dto.request.BatchTagAssignmentRequest;
import iuh.fit.contactservice.dto.request.BulkTargetRequest;
import iuh.fit.contactservice.dto.request.ContactSearchCriteria;
import iuh.fit.contactservice.dto.request.CreateContactNoteRequest;
import iuh.fit.contactservice.dto.request.CreateContactRequest;
import iuh.fit.contactservice.dto.request.CreateGuestContactRequest;
import iuh.fit.contactservice.dto.request.IdentifyContactRequest;
import iuh.fit.contactservice.dto.request.UpdateContactRequest;
import iuh.fit.contactservice.dto.response.ContactChannelResponse;
import iuh.fit.contactservice.dto.response.ContactNoteResponse;
import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.dto.response.TagResponse;
import iuh.fit.contactservice.event.ContactMergedEvent;
import iuh.fit.contactservice.mapper.ContactMapper;
import iuh.fit.contactservice.model.*;
import iuh.fit.contactservice.repository.ChannelRepository;
import iuh.fit.contactservice.repository.CompanyRepository;
import iuh.fit.contactservice.repository.ContactNoteRepository;
import iuh.fit.contactservice.repository.ContactRepository;
import iuh.fit.contactservice.repository.ContactSpecifications;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
public class ContactService {
    private final ContactRepository contactRepository;
    private final ContactMapper contactMapper;
    private final ChannelRepository channelRepository;
    private final ContactNoteRepository contactNoteRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final TaxonomyServiceClient taxonomyServiceClient;
    private final CompanyRepository companyRepository;
    private final AttributeValueService attributeValueService;
    private final SegmentService segmentService;
    private final TransactionTemplate transactionTemplate;

    public ContactService(ContactRepository contactRepository, ContactMapper contactMapper,
            ChannelRepository channelRepository, ContactNoteRepository contactNoteRepository,
            ApplicationEventPublisher eventPublisher, TaxonomyServiceClient taxonomyServiceClient,
            CompanyRepository companyRepository, AttributeValueService attributeValueService,
            SegmentService segmentService, TransactionTemplate transactionTemplate) {
        this.contactRepository = contactRepository;
        this.contactMapper = contactMapper;
        this.channelRepository = channelRepository;
        this.contactNoteRepository = contactNoteRepository;
        this.eventPublisher = eventPublisher;
        this.taxonomyServiceClient = taxonomyServiceClient;
        this.companyRepository = companyRepository;
        this.attributeValueService = attributeValueService;
        this.segmentService = segmentService;
        this.transactionTemplate = transactionTemplate;
    }

    @Transactional(readOnly = true)
    public ContactResponse getContactById(String id, String tenantId) {
        Contact contact = contactRepository.findByTenantIdAndId(tenantId, id);
        if (contact == null) {
            return null;
        }
        ContactResponse response = contactMapper.toContactResponse(contact);
        response.setChannels(loadChannelsFor(List.of(id)).getOrDefault(id, List.of()));
        response.setTags(loadTagsFor(tenantId, List.of(id)).getOrDefault(id, List.of()));
        return response;
    }

    @Transactional(readOnly = true)
    public List<ContactResponse> getContactsByIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }

        List<Contact> contacts = contactRepository.findByIdIn(ids.stream().toList());
        List<String> contactIds = contacts.stream().map(Contact::getId).toList();
        Map<String, List<ContactChannelResponse>> channelsByContact = loadChannelsFor(contactIds);

        // getContactsByIds khong nhan tenantId (dung cho goi Feign noi bo, xem
        // ContactController) - contact co the thuoc nhieu tenant khac nhau, nen
        // gom theo tenantId cua chinh tung contact truoc khi goi taxonomy-service.
        Map<String, List<TagResponse>> tagsByContact = new HashMap<>();
        Map<String, List<Contact>> byTenant = contacts.stream().collect(Collectors.groupingBy(Contact::getTenantId));
        for (Map.Entry<String, List<Contact>> entry : byTenant.entrySet()) {
            List<String> idsForTenant = entry.getValue().stream().map(Contact::getId).toList();
            tagsByContact.putAll(loadTagsFor(entry.getKey(), idsForTenant));
        }

        return contacts.stream().map(contact -> {
            ContactResponse response = contactMapper.toContactResponse(contact);
            response.setChannels(channelsByContact.getOrDefault(contact.getId(), List.of()));
            response.setTags(tagsByContact.getOrDefault(contact.getId(), List.of()));
            return response;
        }).toList();
    }

    @Transactional(readOnly = true)
    public Page<ContactResponse> searchContacts(String tenantId, ContactSearchCriteria criteria, Pageable pageable) {
        List<String> taggedIds = null;
        if (criteria.hasTagFilter()) {
            taggedIds = resolveTaggedContactIds(tenantId, criteria.tagIds());
            if (taggedIds.isEmpty()) {
                return Page.empty(pageable);
            }
        }
        Page<Contact> page = contactRepository.findAll(
                ContactSpecifications.matching(tenantId, criteria, taggedIds), pageable);
        List<String> contactIds = page.getContent().stream().map(Contact::getId).toList();
        Map<String, List<ContactChannelResponse>> channelsByContact = loadChannelsFor(contactIds);
        Map<String, List<TagResponse>> tagsByContact = loadTagsFor(tenantId, contactIds);
        return page.map(contact -> {
            ContactResponse response = contactMapper.toContactResponse(contact);
            response.setChannels(channelsByContact.getOrDefault(contact.getId(), List.of()));
            response.setTags(tagsByContact.getOrDefault(contact.getId(), List.of()));
            return response;
        });
    }

    /**
     * Contact ids carrying any of the tags. Unlike tag display, a tag filter cannot degrade
     * silently when taxonomy-service is down: dropping it would return contacts the
     * user did not ask for, so the request fails with 503 instead.
     */
    private List<String> resolveTaggedContactIds(String tenantId, List<String> tagIds) {
        Set<String> ids = new LinkedHashSet<>();
        try {
            for (String tagId : tagIds) {
                List<String> tagged = taxonomyServiceClient.listEntityIdsForTag(tagId, tenantId, "CONTACT");
                if (tagged != null) {
                    ids.addAll(tagged);
                }
            }
            return List.copyOf(ids);
        } catch (FeignException e) {
            log.warn("Could not resolve contacts for tags {} of tenant {}: {}", tagIds, tenantId, e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Tag filter is temporarily unavailable");
        }
    }

    private Map<String, List<ContactChannelResponse>> loadChannelsFor(List<String> contactIds) {
        if (contactIds.isEmpty()) {
            return Map.of();
        }
        return channelRepository.findByContactIdIn(contactIds).stream()
                .collect(Collectors.groupingBy(
                        channel -> channel.getContact().getId(),
                        Collectors.mapping(contactMapper::toContactChannelResponse, Collectors.toList())));
    }

    private Map<String, List<TagResponse>> loadTagsFor(String tenantId, List<String> contactIds) {
        if (contactIds.isEmpty()) {
            return Map.of();
        }
        BatchTagAssignmentRequest request = BatchTagAssignmentRequest.builder()
                .tenantId(tenantId).entityType("CONTACT").entityIds(contactIds).build();
        try {
            return taxonomyServiceClient.getTagsForEntities(request);
        } catch (FeignException e) {
            log.warn("Could not load tags for {} contacts of tenant {}: {}", contactIds.size(), tenantId,
                    e.getMessage());
            return Map.of();
        }
    }

    @Transactional(readOnly = true)
    public List<ContactChannelResponse> getContactChannels(String contactId, String tenantId) {
        Contact contact = contactRepository.findByTenantIdAndId(tenantId, contactId);
        if (contact == null) {
            return null;
        }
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
    public ContactResponse updateContact(String id, String tenantId, UpdateContactRequest request) {
        Contact contact = contactRepository.findByTenantIdAndId(tenantId, id);
        if (contact == null) {
            return null;
        }
        if (request.getName() != null) contact.setName(request.getName());
        if (request.getEmail() != null) contact.setEmail(request.getEmail());
        if (request.getPhone() != null) contact.setPhone(request.getPhone());
        if (request.getAvatarUrl() != null) contact.setAvatarUrl(request.getAvatarUrl());
        if (request.getEmailSubscribed() != null) contact.setEmailSubscribed(request.getEmailSubscribed());
        return contactMapper.toContactResponse(contactRepository.save(contact));
    }

    @Transactional
    public ContactNoteResponse addContactNote(String contactId, String tenantId, CreateContactNoteRequest request) {
        Contact contact = contactRepository.findByTenantIdAndId(tenantId, contactId);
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
    public List<ContactNoteResponse> getContactNotes(String contactId, String tenantId) {
        Contact contact = contactRepository.findByTenantIdAndId(tenantId, contactId);
        if (contact == null) {
            return null;
        }
        return contactNoteRepository.findByContactIdOrderByCreatedAtDesc(contactId).stream()
                .map(contactMapper::toContactNoteResponse)
                .toList();
    }

    @Transactional
    public ContactResponse identifyContact(String id, String tenantId, IdentifyContactRequest request) {
        Contact contact = contactRepository.findByTenantIdAndId(tenantId, id);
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
    public boolean deleteContact(String id, String tenantId) {
        Contact contact = contactRepository.findByTenantIdAndId(tenantId, id);
        if (contact == null) {
            return false;
        }
        contactRepository.delete(contact);
        return true;
    }

    public String getOrCreateGuestContact(CreateGuestContactRequest request) {
        ChannelType targetChannelType = resolveGuestChannelType(request);
        try {
            return transactionTemplate.execute(status -> findOrCreateGuestContact(request, targetChannelType));
        } catch (DataIntegrityViolationException ex) {
            return transactionTemplate.execute(status -> contactRepository
                    .findByTenantAndChannelUser(request.getTenantId(), targetChannelType, request.getGuestId())
                    .map(Contact::getId)
                    .orElseThrow(() -> ex));
        }
    }

    private ChannelType resolveGuestChannelType(CreateGuestContactRequest request) {
        if (request.getChannelType() != null && !request.getChannelType().isBlank()) {
            try {
                return ChannelType.valueOf(request.getChannelType().toUpperCase());
            } catch (Exception ignored) {
            }
        }
        return ChannelType.WEB_WIDGET;
    }

    private String findOrCreateGuestContact(CreateGuestContactRequest request, ChannelType targetChannelType) {
        Optional<Contact> existing = contactRepository.findByTenantAndChannelUser(
                request.getTenantId(),
                targetChannelType,
                request.getGuestId());
        if (existing.isPresent()) {
            Contact contact = existing.get();
            boolean changed = false;
            String newName = request.getName();
            if (newName != null && !newName.isBlank()
                    && !"Khách hàng vãng lai".equalsIgnoreCase(newName)
                    && !"Khách vãng lai".equalsIgnoreCase(newName)) {

                if ("Khách hàng vãng lai".equalsIgnoreCase(contact.getName())
                        || "Khách vãng lai".equalsIgnoreCase(contact.getName())
                        || "Facebook User".equalsIgnoreCase(contact.getName())
                        || newName.equalsIgnoreCase(contact.getName())) {
                    contact.setName(newName);
                    changed = true;
                    System.out.println(" [contact-service] Đã tự động cập nhật tên Contact thành: " + newName);

                }
            }

            if (isBlank(contact.getEmail()) && !isBlank(request.getEmail())) {
                contact.setEmail(request.getEmail().trim().toLowerCase());
                changed = true;
            }
            if (isBlank(contact.getPhone()) && !isBlank(request.getPhone())) {
                contact.setPhone(request.getPhone().trim());
                changed = true;
            }
            if (request.getAvatarUrl() != null && !request.getAvatarUrl().isBlank()
                    && (contact.getAvatarUrl() == null || contact.getAvatarUrl().isBlank())) {
                contact.setAvatarUrl(request.getAvatarUrl());
                changed = true;
            }
            if (request.getCustomAttributes() != null && !request.getCustomAttributes().isEmpty()) {
                Map<String, Object> current = contact.getCustomAttributes();
                if (current == null) {
                    current = new HashMap<>();
                    contact.setCustomAttributes(current);
                }
                current.putAll(request.getCustomAttributes());
                changed = true;
            }
            if (changed) {
                contactRepository.save(contact);
                System.out.println(" [contact-service] Đã cập nhật guest Contact: " + contact.getId());
            }

            return contact.getId();
        }
        Contact newContact = Contact.builder()
                .tenantId(request.getTenantId())
                .name(request.getName() != null ? request.getName() : "Khách hàng vãng lai")
                .avatarUrl(request.getAvatarUrl())
                .email(isBlank(request.getEmail()) ? null : request.getEmail().trim().toLowerCase())
                .phone(isBlank(request.getPhone()) ? null : request.getPhone().trim())
                .customAttributes(request.getCustomAttributes() != null ? new HashMap<>(request.getCustomAttributes()) : new HashMap<>())
                .type(ContactType.GUEST)
                .status(ContactStatus.ACTIVE)
                .build();
        ContactChannel channelMapping = ContactChannel.builder()
                .channelType(targetChannelType)
                .externalUserId(request.getGuestId())
                .contact(newContact)
                .build();
        newContact.getChannels().add(channelMapping);
        Contact savedContact = contactRepository.saveAndFlush(newContact);
        channelRepository.save(channelMapping);
        System.out.println("saved contact: " + savedContact.getId());
        return savedContact.getId();

    }

    @Transactional
    public ContactResponse updateContactAttributes(String id, String tenantId, Map<String, Object> incoming) {
        Contact contact = contactRepository.findByTenantIdAndId(tenantId, id);
        if (contact == null) {
            return null;
        }
        if (incoming == null || incoming.isEmpty()) {
            return contactMapper.toContactResponse(contact);
        }

        Map<String, Object> current = contact.getCustomAttributes();
        if (current == null) {
            current = new HashMap<>();
            contact.setCustomAttributes(current);
        }
        attributeValueService.applyUpdates(tenantId, "CONTACT", current, incoming);
        return contactMapper.toContactResponse(contactRepository.save(contact));
    }

    @Transactional
    public ContactResponse linkCompany(String contactId, String tenantId, String companyId) {
        Contact contact = contactRepository.findByTenantIdAndId(tenantId, contactId);
        if (contact == null) {
            return null;
        }

        if (companyId == null) {
            contact.setCompany(null);
        } else {
            Company company = companyRepository.findByTenantIdAndId(tenantId, companyId);
            if (company == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Company not found or belongs to another tenant: " + companyId);
            }
            contact.setCompany(company);
        }
        return contactMapper.toContactResponse(contactRepository.save(contact));
    }

    @Transactional
    public TagResponse assignTagToContact(String contactId, String tenantId, String tagId, String createdBy) {
        Contact contact = contactRepository.findByTenantIdAndId(tenantId, contactId);
        if (contact == null) {
            return null;
        }
        AssignTagRequest request = AssignTagRequest.builder()
                .entityType("CONTACT")
                .entityId(contactId)
                .createdBy(createdBy)
                .build();
        return taxonomyServiceClient.assignTag(tagId, tenantId, request);
    }

    @Transactional
    public boolean unassignTagFromContact(String contactId, String tenantId, String tagId) {
        Contact contact = contactRepository.findByTenantIdAndId(tenantId, contactId);
        if (contact == null) {
            return false;
        }
        taxonomyServiceClient.unassignTag(tagId, contactId, tenantId, "CONTACT");
        return true;
    }

    @Transactional(readOnly = true)
    public List<TagResponse> listContactTags(String contactId, String tenantId) {
        Contact contact = contactRepository.findByTenantIdAndId(tenantId, contactId);
        if (contact == null) {
            return null;
        }
        return taxonomyServiceClient.listTagsForEntity(tenantId, "CONTACT", contactId);
    }

    /** Tao thu cong - tu choi ro rang (409) neu email da ton tai, khong tu merge im lang. */
    @Transactional
    public ContactResponse createContact(String tenantId, CreateContactRequest request) {
        boolean hasIdentifyingTrait = (request.getEmail() != null && !request.getEmail().isBlank())
                || (request.getPhone() != null && !request.getPhone().isBlank());
        if (!hasIdentifyingTrait) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Contact requires email or phone");
        }
        if (request.getEmail() != null && !request.getEmail().isBlank()) {
            Contact existing = contactRepository.findFirstByTenantIdAndEmail(tenantId, request.getEmail()).orElse(null);
            if (existing != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "A contact with this email already exists: " + existing.getId());
            }
        }
        Company company = null;
        if (request.getCompanyId() != null) {
            company = companyRepository.findByTenantIdAndId(tenantId, request.getCompanyId());
            if (company == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Company not found: " + request.getCompanyId());
            }
        }
        Contact contact = Contact.builder()
                .tenantId(tenantId).name(request.getName()).email(request.getEmail()).phone(request.getPhone())
                .company(company).type(ContactType.IDENTIFIED).status(ContactStatus.ACTIVE).build();
        return contactMapper.toContactResponse(contactRepository.save(contact));
    }

    private List<String> resolveBulkTargetIds(String tenantId, BulkTargetRequest request) {
        if (request.getContactIds() != null && !request.getContactIds().isEmpty()) {
            return request.getContactIds();
        }
        if (request.getSegmentId() != null) {
            return segmentService.resolveContactIds(tenantId, request.getSegmentId());
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Either contactIds or segmentId must be provided");
    }

    @Transactional
    public int bulkArchive(String tenantId, BulkTargetRequest request) {
        return contactRepository.bulkUpdateStatus(tenantId, resolveBulkTargetIds(tenantId, request), ContactStatus.ARCHIVED);
    }

    @Transactional
    public int bulkUnarchive(String tenantId, BulkTargetRequest request) {
        return contactRepository.bulkUpdateStatus(tenantId, resolveBulkTargetIds(tenantId, request), ContactStatus.ACTIVE);
    }

    @Transactional
    public int bulkSubscribe(String tenantId, BulkTargetRequest request) {
        return contactRepository.bulkUpdateSubscription(tenantId, resolveBulkTargetIds(tenantId, request), true);
    }

    @Transactional
    public int bulkUnsubscribe(String tenantId, BulkTargetRequest request) {
        return contactRepository.bulkUpdateSubscription(tenantId, resolveBulkTargetIds(tenantId, request), false);
    }

    @Transactional
    public int bulkAssignTag(String tenantId, String tagId, BulkTargetRequest request, String createdBy) {
        List<String> ids = resolveBulkTargetIds(tenantId, request);
        for (String id : ids) {
            assignTagToContact(id, tenantId, tagId, createdBy);
        }
        return ids.size();
    }

    @Transactional
    public int bulkUnassignTag(String tenantId, String tagId, BulkTargetRequest request) {
        List<String> ids = resolveBulkTargetIds(tenantId, request);
        for (String id : ids) {
            unassignTagFromContact(id, tenantId, tagId);
        }
        return ids.size();
    }
    @Transactional
    public String getOrCreateEmailContact(String tenantId, String email, String name) {
        Optional<Contact> existing = contactRepository.findFirstByTenantIdAndEmail(tenantId, email);
        if (existing.isPresent()) {
            return existing.get().getId();
        }

        String cleanedName = name;
        if (cleanedName != null) {
            if (cleanedName.contains("<")) {
                cleanedName = cleanedName.substring(0, cleanedName.indexOf('<')).trim();
            }
            cleanedName = cleanedName.replaceAll("^\"|\"$", "").trim();
        }
        if (cleanedName == null || cleanedName.isBlank()) {
            cleanedName = email;
        }


        Contact newContact = Contact.builder()
                .tenantId(tenantId)
                .name(cleanedName)
                .email(email)
                .type(ContactType.IDENTIFIED)
                .status(ContactStatus.ACTIVE)
                .build();

        ContactChannel channelMapping = ContactChannel.builder()
                .channelType(ChannelType.EMAIL)
                .externalUserId(email)
                .contact(newContact)
                .build();

        newContact.getChannels().add(channelMapping);
        Contact saved = contactRepository.save(newContact);
        channelRepository.save(channelMapping);

        log.info("[contact-service] Created new email contact: id={}, email={}", saved.getId(), email);
        return saved.getId();
    }


    @Transactional(readOnly = true)
    public void exportContacts(String tenantId, ContactSearchCriteria criteria, String segmentId,
            java.io.Writer writer) throws java.io.IOException {
        List<Contact> contacts;
        if (segmentId != null && !segmentId.isBlank()) {
            contacts = contactRepository.findByIdIn(segmentService.resolveContactIds(tenantId, segmentId));
        } else {
            List<String> taggedIds = criteria.hasTagFilter() ? resolveTaggedContactIds(tenantId, criteria.tagIds()) : null;
            contacts = taggedIds != null && taggedIds.isEmpty()
                    ? List.of()
                    : contactRepository.findAll(ContactSpecifications.matching(tenantId, criteria, taggedIds),
                            Sort.by(Sort.Direction.DESC, "createdAt"));
        }

        try (org.apache.commons.csv.CSVPrinter printer = new org.apache.commons.csv.CSVPrinter(writer,
                org.apache.commons.csv.CSVFormat.DEFAULT.builder()
                        .setHeader("id", "name", "email", "phone", "companyName", "status", "type", "createdAt")
                        .build())) {
            for (Contact contact : contacts) {
                printer.printRecord(
                        contact.getId(), contact.getName(), contact.getEmail(), exportPhoneAsText(contact.getPhone()),
                        contact.getCompany() != null ? contact.getCompany().getName() : "",
                        contact.getStatus(), contact.getType(), contact.getCreatedAt());
            }
        }
    }

    /**
     * Excel tu dong doan cot toan chu so (dac biet co dau + o dau) la Number khi
     * mo CSV bang double-click, lam mat dau + hoac so 0 dau. Dau nhay don o dau
     * gia tri la quy uoc chuan de ep Excel hien thi nhu Text - Excel se an dau
     * nhay nay di khi hien thi. ContactImportService.stripExcelTextPrefix() boc
     * lai dau nhay nay khi doc file import de dam bao round-trip export->import.
     */
    private String exportPhoneAsText(String phone) {
        return (phone == null || phone.isBlank()) ? phone : "'" + phone;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
