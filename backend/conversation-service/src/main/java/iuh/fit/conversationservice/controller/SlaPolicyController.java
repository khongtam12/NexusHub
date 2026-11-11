package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.SlaPolicyRequest;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.SlaPolicyResponse;
import iuh.fit.conversationservice.service.SlaPolicyService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * SLA policy. Thao tác ghi cần settings:general (api-gateway kiểm tra, xem ActionPermissionRegistry).
 * Tenant và người dùng lấy từ header do gateway gắn.
 */
@RestController
@RequestMapping("/api/v1/sla-policies")
@RequiredArgsConstructor
public class SlaPolicyController {

    private static final String TENANT_HEADER = "X-Tenant-Id";
    private static final String USER_HEADER = "X-User-Id";

    private final SlaPolicyService policyService;

    @GetMapping
    public ApiResponse<List<SlaPolicyResponse>> list(@RequestHeader(TENANT_HEADER) String tenantId) {
        return ApiResponse.success(policyService.list(tenantId));
    }

    @GetMapping("/{id}")
    public ApiResponse<SlaPolicyResponse> get(@RequestHeader(TENANT_HEADER) String tenantId, @PathVariable String id) {
        return ApiResponse.success(policyService.get(tenantId, id));
    }

    @PostMapping
    public ApiResponse<SlaPolicyResponse> create(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @RequestBody SlaPolicyRequest request) {
        return ApiResponse.created(policyService.create(tenantId, userId, request));
    }

    @PutMapping("/{id}")
    public ApiResponse<SlaPolicyResponse> update(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id,
            @RequestBody SlaPolicyRequest request) {
        return ApiResponse.success(policyService.update(tenantId, userId, id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@RequestHeader(TENANT_HEADER) String tenantId, @PathVariable String id) {
        policyService.delete(tenantId, id);
        return ApiResponse.noContent();
    }
}
