package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.dto.response.ApiResponse;
import iuh.fit.workspaceservice.dto.response.PlanCatalogResponse;
import iuh.fit.workspaceservice.service.billing.PlanCatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/subscription/plans")
@RequiredArgsConstructor
public class PlanCatalogController {
    private final PlanCatalogService planCatalogService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<PlanCatalogResponse>>> listPlans() {
        return ResponseEntity.ok(ApiResponse.success(planCatalogService.listPublishedPlans()));
    }
}
