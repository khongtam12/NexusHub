package iuh.fit.membershipservice.controller;


import iuh.fit.membershipservice.config.PermissionRegistry;
import iuh.fit.membershipservice.dto.response.ModulePermissionSchemaDto;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/permissions")
public class PermissionController {

    private final PermissionRegistry permissionRegistry;

    public PermissionController(PermissionRegistry permissionRegistry) {
        this.permissionRegistry = permissionRegistry;
    }

    // Endpoint giúp Frontend lấy cấu hình toàn bộ các Module để render UI mời thành viên
    @GetMapping("/schema")
    public ResponseEntity<List<ModulePermissionSchemaDto>> getPermissionSchema() {
        return ResponseEntity.ok(permissionRegistry.getAllModuleSchemas());
    }
}
