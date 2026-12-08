package iuh.fit.contactservice.controller;

import iuh.fit.contactservice.dto.request.CreateCompanyRequest;
import iuh.fit.contactservice.dto.request.UpdateCompanyRequest;
import iuh.fit.contactservice.dto.response.CompanyResponse;
import iuh.fit.contactservice.dto.response.TagResponse;
import iuh.fit.contactservice.service.CompanyService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/companies")
public class CompanyController {
    private final CompanyService companyService;

    public CompanyController(CompanyService companyService) {
        this.companyService = companyService;
    }

    @PostMapping
    public ResponseEntity<CompanyResponse> createCompany(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody CreateCompanyRequest request) {
        return ResponseEntity.ok(companyService.createCompany(tenantId, request));
    }

    @GetMapping
    public ResponseEntity<Page<CompanyResponse>> listCompanies(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer createdWithinDays,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        if (createdWithinDays != null && (createdWithinDays < 1 || createdWithinDays > 3650)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "createdWithinDays must be between 1 and 3650");
        }
        return ResponseEntity.ok(companyService.searchCompanies(tenantId, q, createdWithinDays, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<CompanyResponse> getCompanyById(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        CompanyResponse company = companyService.getCompanyById(tenantId, id);
        return company == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(company);
    }

    @PatchMapping("/{id}")
    public ResponseEntity<CompanyResponse> updateCompany(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody UpdateCompanyRequest request) {
        CompanyResponse updated = companyService.updateCompany(tenantId, id, request);
        return updated == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteCompany(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        boolean deleted = companyService.deleteCompany(tenantId, id);
        return deleted ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @PatchMapping("/{id}/attributes")
    public ResponseEntity<CompanyResponse> updateCompanyAttributes(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody Map<String, Object> attributes) {
        CompanyResponse updated = companyService.updateCompanyAttributes(tenantId, id, attributes);
        return updated == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(updated);
    }

    @PostMapping("/{id}/tags/{tagId}")
    public ResponseEntity<TagResponse> assignTag(@PathVariable String id, @PathVariable String tagId,
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestParam(required = false) String createdBy) {
        TagResponse response = companyService.assignTag(id, tenantId, tagId, createdBy);
        return response == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}/tags/{tagId}")
    public ResponseEntity<Void> unassignTag(@PathVariable String id, @PathVariable String tagId,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        boolean removed = companyService.unassignTag(id, tenantId, tagId);
        return removed ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @GetMapping("/{id}/tags")
    public ResponseEntity<List<TagResponse>> listTags(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
        List<TagResponse> tags = companyService.listTags(id, tenantId);
        return tags == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(tags);
    }
}
