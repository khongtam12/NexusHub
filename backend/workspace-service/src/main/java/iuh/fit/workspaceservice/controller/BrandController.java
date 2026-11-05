package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.dto.request.BrandRequest;
import iuh.fit.workspaceservice.dto.response.BrandResponse;
import iuh.fit.workspaceservice.service.BrandService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/brands")
public class BrandController {
    private static final String TENANT_HEADER = "X-Tenant-Id";
    private static final String USER_HEADER = "X-User-Id";

    private final BrandService brandService;

    public BrandController(BrandService brandService) {
        this.brandService = brandService;
    }

    @GetMapping
    public ResponseEntity<List<BrandResponse>> listBrands(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestParam(defaultValue = "false") boolean includeArchived) {
        return ResponseEntity.ok(brandService.listBrands(tenantId, includeArchived));
    }

    @PostMapping
    public ResponseEntity<BrandResponse> createBrand(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(value = USER_HEADER, required = false) String userId,
            @RequestBody BrandRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(brandService.createBrand(tenantId, userId, request));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<BrandResponse> updateBrand(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(value = USER_HEADER, required = false) String userId,
            @PathVariable String id,
            @RequestBody BrandRequest request) {
        return ResponseEntity.ok(brandService.updateBrand(tenantId, userId, id, request));
    }

    @PutMapping("/{id}/default")
    public ResponseEntity<BrandResponse> setDefaultBrand(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(value = USER_HEADER, required = false) String userId,
            @PathVariable String id) {
        return ResponseEntity.ok(brandService.setDefaultBrand(tenantId, userId, id));
    }

    @PutMapping("/{id}/archive")
    public ResponseEntity<BrandResponse> archiveBrand(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(value = USER_HEADER, required = false) String userId,
            @PathVariable String id) {
        return ResponseEntity.ok(brandService.archiveBrand(tenantId, userId, id));
    }

    @PutMapping("/{id}/unarchive")
    public ResponseEntity<BrandResponse> unarchiveBrand(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(value = USER_HEADER, required = false) String userId,
            @PathVariable String id) {
        return ResponseEntity.ok(brandService.unarchiveBrand(tenantId, userId, id));
    }
}
