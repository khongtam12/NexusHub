package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.dto.request.CreateAiCreditTopupOrderRequest;
import iuh.fit.workspaceservice.dto.response.AiCreditTopupConfigResponse;
import iuh.fit.workspaceservice.dto.response.AiCreditTopupGrantResponse;
import iuh.fit.workspaceservice.dto.response.AiCreditTopupOrderResponse;
import iuh.fit.workspaceservice.dto.response.ApiResponse;
import iuh.fit.workspaceservice.service.WorkspaceAccessGuard;
import iuh.fit.workspaceservice.service.billing.AiCreditTopupService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/ai-credits")
@RequiredArgsConstructor
public class AiCreditTopupController {

    private final AiCreditTopupService topupService;
    private final WorkspaceAccessGuard workspaceAccessGuard;

    @GetMapping("/topup-config")
    public ResponseEntity<ApiResponse<AiCreditTopupConfigResponse>> getConfig(
            @PathVariable String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(topupService.getConfig(tenantId)));
    }

    @PostMapping("/topup-orders")
    public ResponseEntity<ApiResponse<AiCreditTopupOrderResponse>> createOrder(
            @PathVariable String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId,
            @RequestBody CreateAiCreditTopupOrderRequest request) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(
                topupService.createOrder(tenantId, callerUserId, request)));
    }

    @GetMapping("/topup-orders/{orderId}")
    public ResponseEntity<ApiResponse<AiCreditTopupOrderResponse>> getOrder(
            @PathVariable String tenantId,
            @PathVariable String orderId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(topupService.getOrder(tenantId, orderId)));
    }

    @GetMapping("/topup-orders")
    public ResponseEntity<ApiResponse<List<AiCreditTopupOrderResponse>>> listOrders(
            @PathVariable String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(topupService.listOrders(tenantId)));
    }

    @GetMapping("/topup-grants")
    public ResponseEntity<ApiResponse<List<AiCreditTopupGrantResponse>>> listGrants(
            @PathVariable String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(topupService.listGrants(tenantId)));
    }

    @PostMapping("/topup-orders/{orderId}/mock-pay")
    public ResponseEntity<ApiResponse<AiCreditTopupOrderResponse>> mockPayOrder(
            @PathVariable String tenantId,
            @PathVariable String orderId,
            @RequestHeader(value = "X-User-Id", required = false) String callerUserId) {
        workspaceAccessGuard.requireSettingsPermission(tenantId, callerUserId, "settings:billing");
        return ResponseEntity.ok(ApiResponse.success(topupService.mockPayOrder(tenantId, orderId)));
    }
}

