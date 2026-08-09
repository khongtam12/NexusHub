package iuh.fit.contactservice.controller;

import iuh.fit.contactservice.dto.request.CreateContactNoteRequest;
import iuh.fit.contactservice.dto.request.CreateGuestContactRequest;
import iuh.fit.contactservice.dto.request.IdentifyContactRequest;
import iuh.fit.contactservice.dto.request.UpdateContactRequest;
import iuh.fit.contactservice.dto.response.ContactChannelResponse;
import iuh.fit.contactservice.dto.response.ContactNoteResponse;
import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.model.ChannelType;
import iuh.fit.contactservice.model.ContactStatus;
import iuh.fit.contactservice.model.ContactType;
import iuh.fit.contactservice.service.ContactService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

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
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(contactService.searchContacts(tenantId, status, type, q, pageable));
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
    public ResponseEntity<List<ContactChannelResponse>> getContactChannels(@PathVariable String id) {
        return ResponseEntity.ok(contactService.getContactChannels(id));
    }

    @GetMapping("/{id}/notes")
    public ResponseEntity<List<ContactNoteResponse>> getContactNotes(@PathVariable String id) {
        return ResponseEntity.ok(contactService.getContactNotes(id));
    }

    @PostMapping("/{id}/notes")
    public ResponseEntity<ContactNoteResponse> addContactNote(@PathVariable String id, @RequestBody CreateContactNoteRequest request) {
        ContactNoteResponse note = contactService.addContactNote(id, request);
        return note == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(note);
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ContactResponse> updateContact(@PathVariable String id, @RequestBody UpdateContactRequest request) {
        ContactResponse updated = contactService.updateContact(id, request);
        return updated == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(updated);
    }

    @PostMapping("/{id}/identify")
    public ResponseEntity<ContactResponse> identifyContact(@PathVariable String id, @RequestBody IdentifyContactRequest request) {
        ContactResponse identified = contactService.identifyContact(id, request);
        return identified == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(identified);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteContact(@PathVariable String id) {
        boolean deleted = contactService.deleteContact(id);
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
}
