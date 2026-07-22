package iuh.fit.notificationservice.repository;

import iuh.fit.notificationservice.model.Notification;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface NotificationRepository extends MongoRepository<Notification, String> {
    List<Notification> findByTenantId(String tenantId);
    List<Notification> findByRecipientId(String recipientId);
    List<Notification> findByRecipientIdAndIsRead(String recipientId, boolean isRead);
    List<Notification> findByRecipientEmail(String recipientEmail);
}
