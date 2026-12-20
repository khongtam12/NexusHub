package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.dto.request.UpdateAiCreditTopupPricingRequest;
import iuh.fit.workspaceservice.dto.response.AiCreditTopupPricingResponse;
import iuh.fit.workspaceservice.dto.response.ApiResponse;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.TenantAdminAuthenticationFilter;
import iuh.fit.workspaceservice.service.billing.AdminAiCreditTopupPricingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/ai-credits/topup-pricing")
@RequiredArgsConstructor
public class AdminAiCreditTopupPricingController {

    private final AdminAiCreditTopupPricingService pricingService;

    @GetMapping
    public ResponseEntity<ApiResponse<AiCreditTopupPricingResponse>> getPricing() {
        return ResponseEntity.ok(ApiResponse.success(pricingService.getPricing()));
    }

    @PutMapping
    public ResponseEntity<ApiResponse<AiCreditTopupPricingResponse>> updatePricing(
            @RequestBody UpdateAiCreditTopupPricingRequest request,
            @RequestAttribute(TenantAdminAuthenticationFilter.ADMIN_ACTOR_ATTRIBUTE) AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(pricingService.updatePricing(request, actor)));
    }
}

