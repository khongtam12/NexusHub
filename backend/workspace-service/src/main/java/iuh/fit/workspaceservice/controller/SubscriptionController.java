package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.dto.request.SubscriptionChangePreviewRequest;
import iuh.fit.workspaceservice.dto.response.ApiResponse;
import iuh.fit.workspaceservice.dto.response.SubscriptionChangePreviewResponse;
import iuh.fit.workspaceservice.dto.response.SubscriptionChangeResponse;
import iuh.fit.workspaceservice.dto.response.SubscriptionOverviewResponse;
import iuh.fit.workspaceservice.dto.response.SubscriptionSummaryResponse;
import iuh.fit.workspaceservice.service.WorkspaceAccessGuard;
import iuh.fit.workspaceservice.service.billing.EntitlementService;
import iuh.fit.workspaceservice.service.billing.ResolvedEntitlements;
import iuh.fit.workspaceservice.service.billing.SubscriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/subscription")
@RequiredArgsConstructor
public class SubscriptionController {
    private final SubscriptionService subscriptionService;
    private final EntitlementService entitlementService;
    private final WorkspaceAccessGuard workspaceAccessGuard;

    @GetMapping
    public ResponseEntity<ApiResponse<SubscriptionOverviewResponse>> overview(@PathVariable String tenantId) {
        return ResponseEntity.ok(ApiResponse.success(subscriptionService.getOverview(tenantId)));
    }

    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<SubscriptionSummaryResponse>> summary(@PathVariable String tenantId) {
        return ResponseEntity.ok(ApiResponse.success(subscriptionService.getSummary(tenantId)));
    }

    @GetMapping("/entitlements")
    public ResponseEntity<ApiResponse<ResolvedEntitlements>> entitlements(@PathVariable String tenantId) {
        subscriptionService.ensureSubscription(tenantId);
        return ResponseEntity.ok(ApiResponse.success(entitlementService.resolve(tenantId)));
    }

    @PostMapping("/change-preview")
    public ResponseEntity<ApiResponse<SubscriptionChangePreviewResponse>> previewChange(
            @PathVariable String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId,
            @RequestBody SubscriptionChangePreviewRequest request) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(subscriptionService.previewChange(tenantId, request)));
    }

    @PostMapping("/simulate-checkout")
    public ResponseEntity<ApiResponse<SubscriptionOverviewResponse>> simulateCheckout(
            @PathVariable String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId,
            @RequestBody SubscriptionChangePreviewRequest request) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(
                subscriptionService.simulateCheckout(tenantId, callerUserId, request)));
    }

    @GetMapping("/changes/current")
    public ResponseEntity<ApiResponse<SubscriptionChangeResponse>> currentChange(
            @PathVariable String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(
                subscriptionService.getScheduledChange(tenantId).orElse(null)));
    }
}
