package iuh.fit.identityservice.dto.request;

import iuh.fit.identityservice.model.enums.AnnouncementLevel;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class UpsertAnnouncementRequest {
    private String id;

    @NotBlank(message = "Tiêu đề thông báo không được để trống")
    private String title;

    @NotBlank(message = "Nội dung thông báo không được để trống")
    private String content;

    private AnnouncementLevel level = AnnouncementLevel.INFO;

    private boolean active = true;

    private LocalDateTime startsAt;

    private LocalDateTime endsAt;

    private String reason;
}

