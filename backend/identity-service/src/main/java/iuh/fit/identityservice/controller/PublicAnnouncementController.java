package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.response.AnnouncementResponse;
import iuh.fit.identityservice.dto.response.ApiResponse;
import iuh.fit.identityservice.service.AdminAnnouncementService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/auth/announcements")
@RequiredArgsConstructor
public class PublicAnnouncementController {

    private final AdminAnnouncementService announcementService;

    @GetMapping("/active")
    public ResponseEntity<ApiResponse<List<AnnouncementResponse>>> getActiveAnnouncements() {
        return ResponseEntity.ok(ApiResponse.success(announcementService.getActive()));
    }
}
