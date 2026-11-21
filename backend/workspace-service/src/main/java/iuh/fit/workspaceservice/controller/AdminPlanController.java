package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.dto.request.UpdateAdminPlanRequest;
import iuh.fit.workspaceservice.dto.response.AdminPlanResponse;
import iuh.fit.workspaceservice.dto.response.ApiResponse;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.TenantAdminAuthenticationFilter;
import iuh.fit.workspaceservice.service.billing.AdminPlanService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/plans")
@RequiredArgsConstructor
public class AdminPlanController {

    private final AdminPlanService adminPlanService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<AdminPlanResponse>>> listPlans() {
        return ResponseEntity.ok(ApiResponse.success(adminPlanService.listPlans()));
    }

    @PatchMapping("/{planId}")
    public ResponseEntity<ApiResponse<AdminPlanResponse>> updatePlan(
            @PathVariable String planId,
            @RequestBody UpdateAdminPlanRequest request,
            @RequestAttribute(TenantAdminAuthenticationFilter.ADMIN_ACTOR_ATTRIBUTE) AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(adminPlanService.updatePlan(planId, request, actor)));
    }
}

