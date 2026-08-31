package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.request.UpdateHelpCenterSettingsRequest;
import iuh.fit.knowledgeservice.dto.response.HelpCenterSettingsResponse;
import iuh.fit.knowledgeservice.service.HelpCenterSettingsService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

// knowledge-helpcenter-admin-plan-v0.1.md §4 P2. Route dung /helpcenter/settings
// (KHONG duoc dat duoi /public/) -- nam duoi /api/v1/knowledge/** da duoc
// AuthorizationFilter map module "knowledge" o api-gateway, khong tu check
// quyen o day (dung pattern KnowledgeFolderController).
@RestController
@RequestMapping("/api/v1/knowledge/helpcenter/settings")
public class HelpCenterSettingsController {
    private final HelpCenterSettingsService settingsService;

    public HelpCenterSettingsController(HelpCenterSettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @GetMapping
    public ResponseEntity<HelpCenterSettingsResponse> getSettings(@RequestHeader("X-Tenant-Id") String tenantId) {
        return ResponseEntity.ok(settingsService.getOrCreateForAdmin(tenantId));
    }

    @PutMapping
    public ResponseEntity<HelpCenterSettingsResponse> updateSettings(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @RequestBody UpdateHelpCenterSettingsRequest request) {
        return ResponseEntity.ok(settingsService.update(tenantId, userId, request));
    }
}
