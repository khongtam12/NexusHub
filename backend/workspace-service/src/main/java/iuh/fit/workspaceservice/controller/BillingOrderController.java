package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.dto.request.CreateBillingOrderRequest;
import iuh.fit.workspaceservice.dto.response.ApiResponse;
import iuh.fit.workspaceservice.dto.response.BillingOrderResponse;
import iuh.fit.workspaceservice.service.WorkspaceAccessGuard;
import iuh.fit.workspaceservice.service.billing.BillingCheckoutService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/billing/orders")
@RequiredArgsConstructor
public class BillingOrderController {
    private final BillingCheckoutService checkoutService;
    private final WorkspaceAccessGuard workspaceAccessGuard;

    @PostMapping
    public ResponseEntity<ApiResponse<BillingOrderResponse>> create(
            @PathVariable String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId,
            @RequestBody CreateBillingOrderRequest request) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(checkoutService.createOrder(tenantId, callerUserId, request)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<BillingOrderResponse>>> list(
            @PathVariable String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(checkoutService.listOrders(tenantId)));
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<ApiResponse<BillingOrderResponse>> get(
            @PathVariable String tenantId,
            @PathVariable String orderId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(checkoutService.getOrder(tenantId, orderId)));
    }

    @PostMapping("/{orderId}/retry")
    public ResponseEntity<ApiResponse<BillingOrderResponse>> retry(
            @PathVariable String tenantId,
            @PathVariable String orderId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(checkoutService.retry(tenantId, orderId)));
    }

    @PostMapping("/{orderId}/cancel")
    public ResponseEntity<ApiResponse<BillingOrderResponse>> cancel(
            @PathVariable String tenantId,
            @PathVariable String orderId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(checkoutService.cancel(tenantId, orderId)));
    }

    @PostMapping("/{orderId}/mock-confirm")
    public ResponseEntity<ApiResponse<BillingOrderResponse>> confirmMock(
            @PathVariable String tenantId,
            @PathVariable String orderId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(checkoutService.confirmMockPayment(tenantId, orderId)));
    }
}
