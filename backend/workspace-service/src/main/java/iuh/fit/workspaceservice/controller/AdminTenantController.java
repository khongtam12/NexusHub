package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.dto.request.AdjustAiCreditsRequest;
import iuh.fit.workspaceservice.dto.request.AdminResolveReviewOrderRequest;
import iuh.fit.workspaceservice.dto.request.AdminSubscriptionReasonRequest;
import iuh.fit.workspaceservice.dto.request.ChangeTenantStatusRequest;
import iuh.fit.workspaceservice.dto.request.RestoreTenantRequest;
import iuh.fit.workspaceservice.dto.request.UpdateTenantQuotaRequest;
import iuh.fit.workspaceservice.dto.response.AdminTenantDetailResponse;
import iuh.fit.workspaceservice.dto.response.AdminTenantDiagnosticsResponse;
import iuh.fit.workspaceservice.dto.response.AdminTenantResponse;
import iuh.fit.workspaceservice.dto.response.AdminTenantStatsResponse;
import iuh.fit.workspaceservice.dto.response.AdminTenantSubscriptionResponse;
import iuh.fit.workspaceservice.dto.response.AiCreditAdjustmentResponse;
import iuh.fit.workspaceservice.dto.response.ApiResponse;
import iuh.fit.workspaceservice.dto.response.PageResponse;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.TenantAdminAuthenticationFilter;
import iuh.fit.workspaceservice.service.AdminTenantDiagnosticsService;
import iuh.fit.workspaceservice.service.AdminTenantService;
import iuh.fit.workspaceservice.service.billing.AdminAiCreditService;
import iuh.fit.workspaceservice.service.billing.AdminSubscriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/tenants")
@RequiredArgsConstructor
public class AdminTenantController {

    private static final int MAX_PAGE_SIZE = 100;

    private final AdminTenantService adminTenantService;
    private final AdminTenantDiagnosticsService adminTenantDiagnosticsService;
    private final AdminSubscriptionService adminSubscriptionService;
    private final AdminAiCreditService adminAiCreditService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<AdminTenantResponse>>> search(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) TenantStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        PageRequest pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Order.desc("createdAt").nullsLast(), Sort.Order.asc("name")));

        return ResponseEntity.ok(ApiResponse.success(
                PageResponse.of(adminTenantService.search(query, status, pageable), r -> r)));
    }

    @GetMapping("/stats")
    public ResponseEntity<ApiResponse<AdminTenantStatsResponse>> stats() {
        return ResponseEntity.ok(ApiResponse.success(adminTenantService.stats()));
    }

    @GetMapping("/{tenantId}")
    public ResponseEntity<ApiResponse<AdminTenantDetailResponse>> getById(@PathVariable String tenantId) {
        return ResponseEntity.ok(ApiResponse.success(adminTenantService.getById(tenantId)));
    }

    @GetMapping("/{tenantId}/diagnostics")
    public ResponseEntity<ApiResponse<AdminTenantDiagnosticsResponse>> diagnostics(@PathVariable String tenantId) {
        return ResponseEntity.ok(ApiResponse.success(adminTenantDiagnosticsService.diagnostics(tenantId)));
    }

    @GetMapping("/{tenantId}/subscription")
    public ResponseEntity<ApiResponse<AdminTenantSubscriptionResponse>> subscription(@PathVariable String tenantId) {
        return ResponseEntity.ok(ApiResponse.success(adminSubscriptionService.getSubscription(tenantId)));
    }

    @PostMapping("/{tenantId}/subscription/suspend")
    public ResponseEntity<ApiResponse<AdminTenantSubscriptionResponse>> suspendSubscription(
            @PathVariable String tenantId,
            @RequestBody AdminSubscriptionReasonRequest request,
            @RequestAttribute(TenantAdminAuthenticationFilter.ADMIN_ACTOR_ATTRIBUTE) AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(
                adminSubscriptionService.suspendSubscription(tenantId, request == null ? null : request.reason(), actor)));
    }

    @PostMapping("/{tenantId}/subscription/lift-suspension")
    public ResponseEntity<ApiResponse<AdminTenantSubscriptionResponse>> liftSubscriptionSuspension(
            @PathVariable String tenantId,
            @RequestBody AdminSubscriptionReasonRequest request,
            @RequestAttribute(TenantAdminAuthenticationFilter.ADMIN_ACTOR_ATTRIBUTE) AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(
                adminSubscriptionService.liftSuspension(tenantId, request == null ? null : request.reason(), actor)));
    }

    @PostMapping("/{tenantId}/billing/orders/{orderId}/resolve-review")
    public ResponseEntity<ApiResponse<AdminTenantSubscriptionResponse>> resolveReviewOrder(
            @PathVariable String tenantId,
            @PathVariable String orderId,
            @RequestBody AdminResolveReviewOrderRequest request,
            @RequestAttribute(TenantAdminAuthenticationFilter.ADMIN_ACTOR_ATTRIBUTE) AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(
                adminSubscriptionService.resolveReviewOrder(tenantId, orderId, request, actor)));
    }

    @PatchMapping("/{tenantId}/status")
    public ResponseEntity<ApiResponse<AdminTenantResponse>> changeStatus(
            @PathVariable String tenantId,
            @RequestBody ChangeTenantStatusRequest request,
            @RequestAttribute(TenantAdminAuthenticationFilter.ADMIN_ACTOR_ATTRIBUTE) AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(
                adminTenantService.changeStatus(tenantId, request.status(), request.reason(), actor)));
    }

    @PatchMapping("/{tenantId}/quota")
    public ResponseEntity<ApiResponse<AdminTenantResponse>> updateQuota(
            @PathVariable String tenantId,
            @RequestBody UpdateTenantQuotaRequest request,
            @RequestAttribute(TenantAdminAuthenticationFilter.ADMIN_ACTOR_ATTRIBUTE) AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(
                adminTenantService.updateQuota(tenantId, request.activeMode(), request.reason(), actor)));
    }

    @PostMapping("/{tenantId}/ai-credits/adjust")
    public ResponseEntity<ApiResponse<AiCreditAdjustmentResponse>> adjustAiCredits(
            @PathVariable String tenantId,
            @RequestBody AdjustAiCreditsRequest request,
            @RequestAttribute(TenantAdminAuthenticationFilter.ADMIN_ACTOR_ATTRIBUTE) AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(
                adminAiCreditService.adjustAiCredits(tenantId, request, actor)));
    }

    @DeleteMapping("/{tenantId}")
    public ResponseEntity<ApiResponse<AdminTenantResponse>> delete(
            @PathVariable String tenantId,
            @RequestParam String reason,
            @RequestAttribute(TenantAdminAuthenticationFilter.ADMIN_ACTOR_ATTRIBUTE) AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(adminTenantService.delete(tenantId, reason, actor)));
    }

    @PostMapping("/{tenantId}/restore")
    public ResponseEntity<ApiResponse<AdminTenantResponse>> restore(
            @PathVariable String tenantId,
            @RequestBody RestoreTenantRequest request,
            @RequestAttribute(TenantAdminAuthenticationFilter.ADMIN_ACTOR_ATTRIBUTE) AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(
                adminTenantService.restore(tenantId, request.reason(), actor)));
    }
}
