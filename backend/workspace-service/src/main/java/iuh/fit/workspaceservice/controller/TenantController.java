package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.dto.WorkspaceConfigDto;
import iuh.fit.workspaceservice.dto.request.TenantDTO;
import iuh.fit.workspaceservice.dto.request.UpdateWorkspaceSettingsRequest;
import iuh.fit.workspaceservice.dto.response.ApiResponse;
import iuh.fit.workspaceservice.dto.response.TenantResponse;
import iuh.fit.workspaceservice.dto.response.TenantStatusResponse;
import iuh.fit.workspaceservice.mapper.TenantMapper;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.service.TenantService;
import iuh.fit.workspaceservice.service.WorkspaceAccessGuard;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/tenant")
public class TenantController {
   private final TenantService tenantService;
   private final TenantMapper tenantMapper;
   private final WorkspaceAccessGuard workspaceAccessGuard;

    public TenantController(TenantService tenantService, TenantMapper tenantMapper,
            WorkspaceAccessGuard workspaceAccessGuard) {
        this.tenantService = tenantService;
        this.tenantMapper = tenantMapper;
        this.workspaceAccessGuard = workspaceAccessGuard;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<TenantResponse>> createTenant(
            @RequestBody TenantDTO dto,
            @RequestHeader(value = "X-User-Id", required = false) String callerId) {
            if (callerId != null && !callerId.isBlank()) {
                dto.setCreatorUserId(callerId);
            }
            Tenant tenant = tenantService.save(dto);
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(ApiResponse.created(tenantMapper.toTenantResponse(tenant)));
    }

    @GetMapping("/user/{userId}")
    public ResponseEntity<ApiResponse<List<TenantResponse>>> getTenantsByUserId(@PathVariable String userId) {
        List<Tenant> tenants = tenantService.getTenantsByUserId(userId);
        List<TenantResponse> response = tenants.stream()
                .map(tenantMapper::toTenantResponse)
                .collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.success(response));
    }
    @GetMapping("/{tenantId}/settings")
    public ResponseEntity<WorkspaceConfigDto> getSettings(@PathVariable String tenantId) {
        return ResponseEntity.ok(tenantService.getWorkspaceSettings(tenantId));
    }
    @GetMapping("/{tenantId}/status")
    public ResponseEntity<TenantStatusResponse> getStatus(@PathVariable String tenantId) {
        return ResponseEntity.ok(new TenantStatusResponse(tenantService.getStatus(tenantId)));
    }
    @PutMapping("/{tenantId}/settings")
    public ResponseEntity<WorkspaceConfigDto> updateSettings(
            @PathVariable String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String callerId,
            @RequestBody UpdateWorkspaceSettingsRequest request) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerId, "settings:general");
        return ResponseEntity.ok(tenantService.updateWorkspaceSettings(tenantId, request));
    }
    @DeleteMapping("/{tenantId}")
    public ResponseEntity<Void> deleteWorkspace(
            @PathVariable String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String callerId,
            @RequestParam String confirmName) {
        workspaceAccessGuard.requireOwner(tenantId, callerId);
        tenantService.deleteWorkspace(tenantId, confirmName);
        return ResponseEntity.noContent().build();
    }

}
