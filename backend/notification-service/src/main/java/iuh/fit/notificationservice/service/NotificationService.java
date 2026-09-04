package iuh.fit.notificationservice.service;

import iuh.fit.notificationservice.dto.NotificationRequest;
import iuh.fit.notificationservice.dto.NotificationResponse;
import iuh.fit.notificationservice.model.DeliveryStatus;
import iuh.fit.notificationservice.model.Notification;
import iuh.fit.notificationservice.model.NotificationType;
import iuh.fit.notificationservice.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final EmailService emailService;

    public NotificationResponse sendNotification(NotificationRequest request) {
        String notificationId = "NTF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        boolean hasEmail = request.getChannelType() == NotificationType.EMAIL 
                || request.getChannelType() == NotificationType.BOTH;

        Notification notification = Notification.builder()
                .id(notificationId)
                .tenantId(request.getTenantId())
                .recipientId(request.getRecipientId())
                .recipientEmail(request.getRecipientEmail())
                .title(request.getTitle())
                .body(request.getBody())
                .channelType(request.getChannelType())
                .payload(request.getPayload())
                .isRead(false)
                .deliveryStatus(DeliveryStatus.PENDING)
                .createdAt(LocalDateTime.now(ZoneOffset.UTC))
                .build();

        Notification saved = notificationRepository.save(notification);

        boolean emailSuccess = false;
        if (hasEmail && request.getRecipientEmail() != null && !request.getRecipientEmail().isBlank()) {
            try {
                emailService.sendRawHtml(
                    request.getRecipientEmail(),
                    request.getTitle(),
                    request.getBody()
                );
                emailSuccess = true;
                log.info("[Notification] Email sent successfully to {}", request.getRecipientEmail());
            } catch (Exception e) {
                log.error("[Notification] Failed to send email to {}: {}", request.getRecipientEmail(), e.getMessage());
                emailSuccess = false;
            }
        }

        // Update status based on sending attempts
        if (hasEmail) {
            if (emailSuccess) {
                saved.setDeliveryStatus(DeliveryStatus.SENT);
                saved.setSentAt(LocalDateTime.now(ZoneOffset.UTC));
            } else {
                saved.setDeliveryStatus(DeliveryStatus.FAILED);
            }
        } else {
            // In-app notifications are instantly available once saved to repository
            saved.setDeliveryStatus(DeliveryStatus.SENT);
            saved.setSentAt(LocalDateTime.now(ZoneOffset.UTC));
        }

        Notification updated = notificationRepository.save(saved);
        return mapToResponse(updated);
    }

    public List<NotificationResponse> getNotificationsByTenant(String tenantId) {
        return notificationRepository.findByTenantId(tenantId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    public List<NotificationResponse> getNotificationsForUser(String userId) {
        return notificationRepository.findByRecipientId(userId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    public List<NotificationResponse> getUnreadNotificationsForUser(String userId) {
        return notificationRepository.findByRecipientIdAndIsRead(userId, false).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    public NotificationResponse markAsRead(String id) {
        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Notification not found with id: " + id));

        notification.setRead(true);
        notification.setReadAt(LocalDateTime.now(ZoneOffset.UTC));
        Notification updated = notificationRepository.save(notification);
        return mapToResponse(updated);
    }

    private NotificationResponse mapToResponse(Notification n) {
        return NotificationResponse.builder()
                .id(n.getId())
                .tenantId(n.getTenantId())
                .recipientId(n.getRecipientId())
                .recipientEmail(n.getRecipientEmail())
                .title(n.getTitle())
                .body(n.getBody())
                .channelType(n.getChannelType())
                .payload(n.getPayload())
                .isRead(n.isRead())
                .deliveryStatus(n.getDeliveryStatus())
                .sentAt(n.getSentAt())
                .createdAt(n.getCreatedAt())
                .readAt(n.getReadAt())
                .build();
    }
}
