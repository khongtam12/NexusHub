package iuh.fit.identityservice.dto.response;

import iuh.fit.identityservice.model.SystemAnnouncement;
import iuh.fit.identityservice.model.enums.AnnouncementLevel;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AnnouncementResponse {
    private String id;
    private String title;
    private String content;
    private AnnouncementLevel level;
    private boolean active;
    private LocalDateTime startsAt;
    private LocalDateTime endsAt;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static AnnouncementResponse from(SystemAnnouncement entity) {
        if (entity == null) return null;
        return AnnouncementResponse.builder()
                .id(entity.getId())
                .title(entity.getTitle())
                .content(entity.getContent())
                .level(entity.getLevel())
                .active(entity.isActive())
                .startsAt(entity.getStartsAt())
                .endsAt(entity.getEndsAt())
                .createdBy(entity.getCreatedBy())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}

