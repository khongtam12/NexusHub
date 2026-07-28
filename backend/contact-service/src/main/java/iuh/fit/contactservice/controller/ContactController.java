package iuh.fit.contactservice.controller;

import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.service.ContactService;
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

    @GetMapping("/{id}")
    public ResponseEntity<ContactResponse> getContactById(@PathVariable String id) {
        ContactResponse contact = contactService.getContactById(id);
        return contact == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(contact);
    }

    @PostMapping("/batch")
    public ResponseEntity<List<ContactResponse>> getContactsByIds(@RequestBody List<String> contactIds) {
        return ResponseEntity.ok(contactService.getContactsByIds(contactIds));
    }
}
