package iuh.fit.notificationservice.model;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Document(collection = "notifications")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString
public class Notification {

    @Id
    private String id;
    
    private String tenantId;
    private String recipientId; // User ID or Member ID if known
    private String recipientEmail;
    private String title;
    private String body;
    private NotificationType channelType; // EMAIL, IN_APP, BOTH
    private String payload; // Store invite details as json

    @Builder.Default
    private boolean isRead = false;

    @Builder.Default
    private DeliveryStatus deliveryStatus = DeliveryStatus.PENDING;

    private LocalDateTime sentAt;

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now(ZoneOffset.UTC);

    private LocalDateTime readAt;
}
