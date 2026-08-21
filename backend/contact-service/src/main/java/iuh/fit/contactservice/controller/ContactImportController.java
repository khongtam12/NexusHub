package iuh.fit.contactservice.controller;

import iuh.fit.contactservice.dto.request.ImportCommitRequest;
import iuh.fit.contactservice.dto.response.ImportCommitResult;
import iuh.fit.contactservice.dto.response.ImportPreviewResponse;
import iuh.fit.contactservice.service.ContactImportService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/contacts/import")
public class ContactImportController {
    private final ContactImportService contactImportService;

    public ContactImportController(ContactImportService contactImportService) {
        this.contactImportService = contactImportService;
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportPreviewResponse> previewImport(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(contactImportService.preview(tenantId, file));
    }

    @PostMapping("/commit")
    public ResponseEntity<ImportCommitResult> commitImport(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody ImportCommitRequest request) {
        return ResponseEntity.ok(contactImportService.commit(tenantId, request));
    }
}
