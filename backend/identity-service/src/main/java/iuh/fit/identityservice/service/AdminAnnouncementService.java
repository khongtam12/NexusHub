package iuh.fit.identityservice.service;

import iuh.fit.identityservice.dto.request.UpsertAnnouncementRequest;
import iuh.fit.identityservice.dto.response.AnnouncementResponse;
import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.SystemAnnouncement;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import iuh.fit.identityservice.repository.SystemAnnouncementRepository;
import iuh.fit.identityservice.security.AdminActor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminAnnouncementService {

    private final SystemAnnouncementRepository announcementRepository;
    private final AdminAuditService auditService;

    public List<AnnouncementResponse> getAll() {
        return announcementRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(AnnouncementResponse::from)
                .toList();
    }

    public List<AnnouncementResponse> getActive() {
        return announcementRepository.findActiveAnnouncements(LocalDateTime.now()).stream()
                .map(AnnouncementResponse::from)
                .toList();
    }

    @Transactional
    public AnnouncementResponse upsert(UpsertAnnouncementRequest request, AdminActor actor) {
        SystemAnnouncement announcement;
        boolean isNew = request.getId() == null || request.getId().isBlank();
        String beforeState = null;

        if (!isNew) {
            announcement = announcementRepository.findById(request.getId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Announcement not found"));
            beforeState = String.format("title=%s,level=%s,active=%s",
                    announcement.getTitle(), announcement.getLevel(), announcement.isActive());
        } else {
            announcement = new SystemAnnouncement();
            announcement.setCreatedBy(actor != null ? actor.email() : "admin");
        }

        announcement.setTitle(request.getTitle().trim());
        announcement.setContent(request.getContent().trim());
        if (request.getLevel() != null) {
            announcement.setLevel(request.getLevel());
        }
        announcement.setActive(request.isActive());
        announcement.setStartsAt(request.getStartsAt());
        announcement.setEndsAt(request.getEndsAt());

        SystemAnnouncement saved = announcementRepository.save(announcement);
        String afterState = String.format("title=%s,level=%s,active=%s",
                saved.getTitle(), saved.getLevel(), saved.isActive());

        if (actor != null) {
            auditService.record(AdminAuditLog.builder()
                    .action(AdminAuditAction.UPSERT_SYSTEM_ANNOUNCEMENT)
                    .targetType("ANNOUNCEMENT")
                    .targetId(saved.getId())
                    .valueBefore(beforeState)
                    .valueAfter(afterState)
                    .reason(request.getReason() != null ? request.getReason() : (isNew ? "Tạo thông báo hệ thống" : "Cập nhật thông báo hệ thống"))
                    .outcome(AdminAuditOutcome.SUCCESS)
                    .build(), actor);
        }

        return AnnouncementResponse.from(saved);
    }

    @Transactional
    public AnnouncementResponse toggleActive(String id, AdminActor actor) {
        SystemAnnouncement announcement = announcementRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Announcement not found"));

        boolean oldStatus = announcement.isActive();
        announcement.setActive(!oldStatus);
        SystemAnnouncement saved = announcementRepository.save(announcement);

        if (actor != null) {
            auditService.record(AdminAuditLog.builder()
                    .action(AdminAuditAction.UPSERT_SYSTEM_ANNOUNCEMENT)
                    .targetType("ANNOUNCEMENT")
                    .targetId(saved.getId())
                    .valueBefore(String.valueOf(oldStatus))
                    .valueAfter(String.valueOf(saved.isActive()))
                    .reason("Chuyển trạng thái hiển thị thông báo")
                    .outcome(AdminAuditOutcome.SUCCESS)
                    .build(), actor);
        }

        return AnnouncementResponse.from(saved);
    }

    @Transactional
    public void delete(String id, String reason, AdminActor actor) {
        SystemAnnouncement announcement = announcementRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Announcement not found"));

        String beforeState = String.format("title=%s,level=%s", announcement.getTitle(), announcement.getLevel());
        announcementRepository.delete(announcement);

        if (actor != null) {
            auditService.record(AdminAuditLog.builder()
                    .action(AdminAuditAction.DELETE_SYSTEM_ANNOUNCEMENT)
                    .targetType("ANNOUNCEMENT")
                    .targetId(id)
                    .valueBefore(beforeState)
                    .reason(reason != null ? reason : "Xoá thông báo hệ thống")
                    .outcome(AdminAuditOutcome.SUCCESS)
                    .build(), actor);
        }
    }
}

