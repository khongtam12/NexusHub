package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.response.ApiResponse;
import iuh.fit.identityservice.dto.response.SystemHealthResponse;
import iuh.fit.identityservice.service.AdminSystemHealthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/system-health")
@RequiredArgsConstructor
public class AdminSystemHealthController {

    private final AdminSystemHealthService adminSystemHealthService;

    @GetMapping
    public ResponseEntity<ApiResponse<SystemHealthResponse>> getSystemHealth() {
        return ResponseEntity.ok(ApiResponse.success(adminSystemHealthService.getSystemHealth()));
    }
}

