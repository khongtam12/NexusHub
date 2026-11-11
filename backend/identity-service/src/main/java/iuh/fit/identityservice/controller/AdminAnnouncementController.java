package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.request.UpsertAnnouncementRequest;
import iuh.fit.identityservice.dto.response.AnnouncementResponse;
import iuh.fit.identityservice.dto.response.ApiResponse;
import iuh.fit.identityservice.security.AdminActor;
import iuh.fit.identityservice.service.AdminAnnouncementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/announcements")
@RequiredArgsConstructor
public class AdminAnnouncementController {

    private final AdminAnnouncementService announcementService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<AnnouncementResponse>>> getAll() {
        return ResponseEntity.ok(ApiResponse.success(announcementService.getAll()));
    }

    @GetMapping("/active")
    public ResponseEntity<ApiResponse<List<AnnouncementResponse>>> getActive() {
        return ResponseEntity.ok(ApiResponse.success(announcementService.getActive()));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<AnnouncementResponse>> upsert(
            @Valid @RequestBody UpsertAnnouncementRequest request,
            @AuthenticationPrincipal AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(announcementService.upsert(request, actor)));
    }

    @PatchMapping("/{id}/toggle")
    public ResponseEntity<ApiResponse<AnnouncementResponse>> toggle(
            @PathVariable String id,
            @AuthenticationPrincipal AdminActor actor) {
        return ResponseEntity.ok(ApiResponse.success(announcementService.toggleActive(id, actor)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable String id,
            @RequestParam(required = false) String reason,
            @AuthenticationPrincipal AdminActor actor) {
        announcementService.delete(id, reason, actor);
        return ResponseEntity.ok(ApiResponse.success(null));
    }
}

