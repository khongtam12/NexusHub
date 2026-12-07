package iuh.fit.contactservice.controller;

import iuh.fit.contactservice.dto.request.BulkTargetRequest;
import iuh.fit.contactservice.dto.request.ContactSearchCriteria;
import iuh.fit.contactservice.dto.request.CreateContactNoteRequest;
import iuh.fit.contactservice.dto.request.CreateContactRequest;
import iuh.fit.contactservice.dto.request.CreateGuestContactRequest;
import iuh.fit.contactservice.dto.request.IdentifyContactRequest;
import iuh.fit.contactservice.dto.request.LinkCompanyRequest;
import iuh.fit.contactservice.dto.request.UpdateContactRequest;
import iuh.fit.contactservice.dto.response.ContactChannelResponse;
import iuh.fit.contactservice.dto.response.ContactNoteResponse;
import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.dto.response.TagResponse;
import iuh.fit.contactservice.model.ChannelType;
import iuh.fit.contactservice.model.ContactStatus;
import iuh.fit.contactservice.model.ContactType;
import iuh.fit.contactservice.service.ContactService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/contacts")
public class ContactController {
    private final ContactService contactService;

    public ContactController(ContactService contactService) {
        this.contactService = contactService;
    }

    @GetMapping
    public ResponseEntity<Page<ContactResponse>> listContacts(
            @RequestParam String tenantId,
            @RequestParam(required = false) ContactStatus status,
            @RequestParam(required = false) ContactType type,
            @RequestParam(required = false) String q,
            @RequestParam(name = "tagId", required = false) List<String> tagIds,
            @RequestParam(required = false) Integer createdWithinDays,
            @RequestParam(required = false) Integer activeWithinDays,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(contactService.searchContacts(tenantId,
                criteria(status, type, q, tagIds, createdWithinDays, activeWithinDays), pageable));
    }

    @PostMapping
    public ResponseEntity<ContactResponse> createContact(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody CreateContactRequest request) {
        return ResponseEntity.ok(contactService.createContact(tenantId, request));
    }

    @GetMapping("/export")
    public void exportContacts(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(required = false) ContactStatus status,
            @RequestParam(required = false) ContactType type,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String segmentId,
            @RequestParam(name = "tagId", required = false) List<String> tagIds,
            @RequestParam(required = false) Integer createdWithinDays,
            @RequestParam(required = false) Integer activeWithinDays,
            HttpServletResponse response) throws IOException {
        ContactSearchCriteria criteria = criteria(status, type, q, tagIds, createdWithinDays, activeWithinDays);
        // setCharacterEncoding phai goi TRUOC getWriter(), neu khong Tomcat mac dinh
        // dung ISO-8859-1 va lam hong chu tieng Viet trong file CSV xuat ra.
        response.setCharacterEncoding("UTF-8");
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"contacts-export.csv\"");
        // Ghi BOM UTF-8 de Excel (nguoi dung Windows) tu nhan dien encoding thay vi
        // doan sai va hien thi chu tieng Viet thanh ky tu la.
        response.getWriter().write('\uFEFF');
        contactService.exportContacts(tenantId, criteria, segmentId, response.getWriter());
    }

    @PostMapping("/bulk/archive")
    public ResponseEntity<Map<String, Integer>> bulkArchive(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody BulkTargetRequest request) {
        return ResponseEntity.ok(Map.of("affected", contactService.bulkArchive(tenantId, request)));
    }

    @PostMapping("/bulk/unarchive")
    public ResponseEntity<Map<String, Integer>> bulkUnarchive(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody BulkTargetRequest request) {
        return ResponseEntity.ok(Map.of("affected", contactService.bulkUnarchive(tenantId, request)));
    }

    @PostMapping("/bulk/subscribe")
    public ResponseEntity<Map<String, Integer>> bulkSubscribe(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody BulkTargetRequest request) {
        return ResponseEntity.ok(Map.of("affected", contactService.bulkSubscribe(tenantId, request)));
    }

    @PostMapping("/bulk/unsubscribe")
    public ResponseEntity<Map<String, Integer>> bulkUnsubscribe(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody BulkTargetRequest request) {
        return ResponseEntity.ok(Map.of("affected", contactService.bulkUnsubscribe(tenantId, request)));
    }

    @PostMapping("/bulk/tags/{tagId}")
    public ResponseEntity<Map<String, Integer>> bulkAssignTag(@PathVariable String tagId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(required = false) String createdBy, @RequestBody BulkTargetRequest request) {
        return ResponseEntity.ok(Map.of("affected", contactService.bulkAssignTag(tenantId, tagId, request, createdBy)));
    }

    @DeleteMapping("/bulk/tags/{tagId}")
    public ResponseEntity<Map<String, Integer>> bulkUnassignTag(@PathVariable String tagId,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody BulkTargetRequest request) {
        return ResponseEntity.ok(Map.of("affected", contactService.bulkUnassignTag(tenantId, tagId, request)));
    }

    @GetMapping("/lookup")
    public ResponseEntity<ContactResponse> lookupContactByChannel(
            @RequestParam String tenantId,
            @RequestParam ChannelType channelType,
            @RequestParam String externalUserId) {
        ContactResponse contact = contactService.lookupContactByChannel(tenantId, channelType, externalUserId);
        return contact == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(contact);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ContactResponse> getContactById(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        ContactResponse contact = contactService.getContactById(id, tenantId);
        return contact == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(contact);
    }

    @GetMapping("/{id}/channels")
    public ResponseEntity<List<ContactChannelResponse>> getContactChannels(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        List<ContactChannelResponse> channels = contactService.getContactChannels(id, tenantId);
        return channels == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(channels);
    }

    @GetMapping("/{id}/notes")
    public ResponseEntity<List<ContactNoteResponse>> getContactNotes(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        List<ContactNoteResponse> notes = contactService.getContactNotes(id, tenantId);
        return notes == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(notes);
    }

    @PostMapping("/{id}/notes")
    public ResponseEntity<ContactNoteResponse> addContactNote(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody CreateContactNoteRequest request) {
        ContactNoteResponse note = contactService.addContactNote(id, tenantId, request);
        return note == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(note);
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ContactResponse> updateContact(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody UpdateContactRequest request) {
        ContactResponse updated = contactService.updateContact(id, tenantId, request);
        return updated == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(updated);
    }

    @PostMapping("/{id}/identify")
    public ResponseEntity<ContactResponse> identifyContact(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody IdentifyContactRequest request) {
        ContactResponse identified = contactService.identifyContact(id, tenantId, request);
        return identified == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(identified);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteContact(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        boolean deleted = contactService.deleteContact(id, tenantId);
        return deleted ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @PostMapping("/batch")
    public ResponseEntity<List<ContactResponse>> getContactsByIds(@RequestBody List<String> contactIds) {
        return ResponseEntity.ok(contactService.getContactsByIds(contactIds));
    }

    @PostMapping("/public/guest")
    public ResponseEntity<String> getOrCreateGuestContact(@RequestBody CreateGuestContactRequest request) {
        String contactId = contactService.getOrCreateGuestContact(request);
        return ResponseEntity.ok(contactId);
    }

    @PutMapping("/{id}/company")
    public ResponseEntity<ContactResponse> linkCompany(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody LinkCompanyRequest request) {
        ContactResponse updated = contactService.linkCompany(id, tenantId, request.getCompanyId());
        return updated == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(updated);
    }

    @PatchMapping("/{id}/attributes")
    public ResponseEntity<ContactResponse> updateContactAttributes(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody Map<String, Object> attributes) {
        ContactResponse updated = contactService.updateContactAttributes(id, tenantId, attributes);
        return updated == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(updated);
    }

    @PostMapping("/{id}/tags/{tagId}")
    public ResponseEntity<TagResponse> assignTag(@PathVariable String id, @PathVariable String tagId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(required = false) String createdBy) {
        TagResponse response = contactService.assignTagToContact(id, tenantId, tagId, createdBy);
        return response == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}/tags/{tagId}")
    public ResponseEntity<Void> unassignTag(@PathVariable String id, @PathVariable String tagId,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        boolean removed = contactService.unassignTagFromContact(id, tenantId, tagId);
        return removed ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @GetMapping("/{id}/tags")
    public ResponseEntity<List<TagResponse>> listTags(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        List<TagResponse> tags = contactService.listContactTags(id, tenantId);
        return tags == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(tags);
    }

    @PostMapping("/get-or-create-email")
    public ResponseEntity<String> getOrCreateEmailContact(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam String email,
            @RequestParam(required = false) String name) {
        String contactId = contactService.getOrCreateEmailContact(tenantId, email, name);
        return ResponseEntity.ok(contactId);
    }


    private static final int MAX_WITHIN_DAYS = 3650;
    private static final int MAX_TAG_FILTERS = 20;

    private static ContactSearchCriteria criteria(ContactStatus status, ContactType type, String q,
            List<String> tagIds, Integer createdWithinDays, Integer activeWithinDays) {
        requireDayWindow("createdWithinDays", createdWithinDays);
        requireDayWindow("activeWithinDays", activeWithinDays);
        if (tagIds != null && tagIds.size() > MAX_TAG_FILTERS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At most " + MAX_TAG_FILTERS + " tags can be filtered at once");
        }
        return new ContactSearchCriteria(status, type, q, tagIds, createdWithinDays, activeWithinDays);
    }

    private static void requireDayWindow(String name, Integer days) {
        if (days != null && (days < 1 || days > MAX_WITHIN_DAYS)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    name + " must be between 1 and " + MAX_WITHIN_DAYS);
        }
    }
}
