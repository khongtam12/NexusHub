package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.dto.request.UpdateAdminPlanRequest;
import iuh.fit.workspaceservice.dto.response.AdminPlanResponse;
import iuh.fit.workspaceservice.dto.response.AdminRevenueStatsResponse;
import iuh.fit.workspaceservice.dto.response.ApiResponse;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.TenantAdminAuthenticationFilter;
import iuh.fit.workspaceservice.service.billing.AdminPlanService;
import iuh.fit.workspaceservice.service.billing.AdminRevenueStatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/plans")
@RequiredArgsConstructor
public class AdminPlanController {

    private final AdminPlanService adminPlanService;
    private final AdminRevenueStatsService revenueStatsService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<AdminPlanResponse>>> listPlans() {
        return ResponseEntity.ok(ApiResponse.success(adminPlanService.listPlans()));
    }

    @GetMapping("/revenue-stats")
    public ResponseEntity<ApiResponse<AdminRevenueStatsResponse>> getRevenueStats(
            @RequestParam(defaultValue = "6") int months,
            @RequestParam(defaultValue = "VND") String currency,
            @RequestParam(defaultValue = "false") boolean includeSandbox,
            @RequestAttribute(TenantAdminAuthenticationFilter.ADMIN_ACTOR_ATTRIBUTE) AdminActor actor) {
        if (!actor.isSuperAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only super admins can view paid order statistics");
        }
        return ResponseEntity.ok(ApiResponse.success(
                revenueStatsService.getPaidOrderStats(months, currency, includeSandbox)));
    }

    @PatchMapping("/{planId}")
    public ResponseEntity<ApiResponse<AdminPlanResponse>> updatePlan(
            @PathVariable String planId,
            @RequestBody UpdateAdminPlanRequest request,
            @RequestAttribute(TenantAdminAuthenticationFilter.ADMIN_ACTOR_ATTRIBUTE) AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(adminPlanService.updatePlan(planId, request, actor)));
    }
}

