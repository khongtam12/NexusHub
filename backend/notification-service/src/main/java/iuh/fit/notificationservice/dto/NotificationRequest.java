package iuh.fit.notificationservice.dto;

import iuh.fit.notificationservice.model.NotificationType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationRequest {
    private String tenantId;
    private String recipientId;
    private String recipientEmail;
    private String title;
    private String body;
    private NotificationType channelType;
    private String payload;
}
