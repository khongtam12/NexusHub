package iuh.fit.notificationservice.listener;

import iuh.fit.notificationservice.dto.event.TenantInvitationCreatedEvent;
import iuh.fit.notificationservice.model.DeliveryStatus;
import iuh.fit.notificationservice.model.Notification;
import iuh.fit.notificationservice.model.NotificationType;
import iuh.fit.notificationservice.repository.NotificationRepository;
import iuh.fit.notificationservice.service.EmailService;
import iuh.fit.notificationservice.service.EmailTemplateType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class InvitationEventListener {

    private final EmailService emailService;
    private final NotificationRepository notificationRepository;

    @RabbitListener(queues = "tenant.invitations")
    public void handleInvitationCreated(TenantInvitationCreatedEvent event) {
        log.info("Received invitation event for email: {}", event.getEmail());

        // Chuẩn bị các biến sẽ được inject vào template invitation.html
        Map<String, Object> variables = Map.of(
            "inviteLink",  event.getInviteLink(),
            "invitedBy",   event.getInvitedBy(),
            "tenantId",    event.getTenantId(),
                "nameInvited",event.getNameInvited()
        );

        // Tạo bản ghi log trước khi gửi
        Notification notification = Notification.builder()
                .id("NTF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .tenantId(event.getTenantId())
                .recipientEmail(event.getEmail())
                .title("Bạn được mời tham gia Workspace của NexusHub")
                .body("Invitation sent via template: " + EmailTemplateType.INVITATION.getTemplatePath())
                .channelType(NotificationType.EMAIL)
                .deliveryStatus(DeliveryStatus.PENDING)
                .build();
        notificationRepository.save(notification);

        try {
            emailService.sendTemplatedEmail(
                event.getEmail(),
                "Bạn được mời tham gia Workspace của NexusHub",
                EmailTemplateType.INVITATION,
                variables
            );
            notification.setDeliveryStatus(DeliveryStatus.SENT);
            notification.setSentAt(LocalDateTime.now(ZoneOffset.UTC));
            log.info("Invitation email sent successfully to {}", event.getEmail());
        } catch (Exception e) {
            notification.setDeliveryStatus(DeliveryStatus.FAILED);
            log.error("Failed to send invitation email to {}: {}", event.getEmail(), e.getMessage());
        } finally {
            notificationRepository.save(notification);
        }
    }
}
