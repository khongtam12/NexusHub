package iuh.fit.membershipservice.controller;

import iuh.fit.membershipservice.dto.request.CreateCustomRoleRequest;
import iuh.fit.membershipservice.dto.response.CustomRoleResponse;
import iuh.fit.membershipservice.service.CustomRoleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/member/roles")
@RequiredArgsConstructor
public class CustomRoleController {

    private final CustomRoleService customRoleService;

    @GetMapping("/tenant/{tenantId}")
    public ResponseEntity<List<CustomRoleResponse>> getCustomRoles(@PathVariable String tenantId) {
        return ResponseEntity.ok(customRoleService.getCustomRolesByTenantId(tenantId));
    }

    @PostMapping("/tenant/{tenantId}")
    public ResponseEntity<CustomRoleResponse> createCustomRole(
            @PathVariable String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String callerId,
            @Valid @RequestBody CreateCustomRoleRequest request) {
        return ResponseEntity.ok(customRoleService.createCustomRole(tenantId, callerId, request));
    }

    @PutMapping("/{roleId}")
    public ResponseEntity<CustomRoleResponse> updateCustomRole(
            @PathVariable String roleId,
            @RequestHeader(value = "X-User-Id", required = false) String callerId,
            @Valid @RequestBody CreateCustomRoleRequest request) {
        return ResponseEntity.ok(customRoleService.updateCustomRole(roleId, callerId, request));
    }

    @DeleteMapping("/{roleId}")
    public ResponseEntity<String> deleteCustomRole(
            @PathVariable String roleId,
            @RequestHeader(value = "X-User-Id", required = false) String callerId) {
        customRoleService.deleteCustomRole(roleId, callerId);
        return ResponseEntity.ok("Deleted custom role successfully");
    }
}
