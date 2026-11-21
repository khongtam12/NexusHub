package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.dto.response.AdminGlobalDiagnosticsResponse;
import iuh.fit.workspaceservice.dto.response.ApiResponse;
import iuh.fit.workspaceservice.service.AdminTenantDiagnosticsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/diagnostics")
@RequiredArgsConstructor
public class AdminDiagnosticsController {

    private final AdminTenantDiagnosticsService adminTenantDiagnosticsService;

    @GetMapping
    public ResponseEntity<ApiResponse<AdminGlobalDiagnosticsResponse>> globalDiagnostics(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String provider,
            @RequestParam(defaultValue = "false") boolean issuesOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                adminTenantDiagnosticsService.globalDiagnostics(query, type, provider, issuesOnly, page, size)));
    }
}

