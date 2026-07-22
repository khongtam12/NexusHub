package iuh.fit.notificationservice.dto;

import iuh.fit.notificationservice.model.DeliveryStatus;
import iuh.fit.notificationservice.model.NotificationType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationResponse {
    private String id;
    private String tenantId;
    private String recipientId;
    private String recipientEmail;
    private String title;
    private String body;
    private NotificationType channelType;
    private String payload;
    private boolean isRead;
    private DeliveryStatus deliveryStatus;
    private LocalDateTime sentAt;
    private LocalDateTime createdAt;
    private LocalDateTime readAt;
}
