package iuh.fit.contactservice.controller;

import iuh.fit.contactservice.dto.request.CreateGuestContactRequest;
import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.model.ChannelType;
import iuh.fit.contactservice.model.Contact;
import iuh.fit.contactservice.model.ContactChannel;
import iuh.fit.contactservice.model.ContactType;
import iuh.fit.contactservice.service.ContactService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/v1/contacts")
public class ContactController {
    private final ContactService contactService;

    public ContactController(ContactService contactService) {
        this.contactService = contactService;
    }

    @GetMapping("/{id}")
    public ResponseEntity<ContactResponse> getContactById(@PathVariable String id) {
        ContactResponse contact = contactService.getContactById(id);
        return contact == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(contact);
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
