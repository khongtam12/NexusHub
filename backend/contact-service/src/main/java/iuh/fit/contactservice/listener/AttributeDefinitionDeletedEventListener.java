package iuh.fit.contactservice.listener;

import iuh.fit.contactservice.dto.event.AttributeDefinitionDeletedEvent;
import iuh.fit.contactservice.repository.CompanyRepository;
import iuh.fit.contactservice.repository.ContactRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lang nghe queue "taxonomy.attribute-definition.deleted" do taxonomy-service
 * publish. Khong tu khai bao lai Queue bean - topology (bao gom dead-letter
 * exchange/queue) do taxonomy-service khai bao duy nhat.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttributeDefinitionDeletedEventListener {
    private final ContactRepository contactRepository;
    private final CompanyRepository companyRepository;

    @RabbitListener(queues = "taxonomy.attribute-definition.deleted")
    @Transactional
    public void handleAttributeDefinitionDeleted(AttributeDefinitionDeletedEvent event) {
        int updated = switch (event.getEntityType()) {
            case "CONTACT" -> contactRepository.removeCustomAttributeKey(event.getTenantId(), event.getAttributeKey());
            case "COMPANY" -> companyRepository.removeCustomAttributeKey(event.getTenantId(), event.getAttributeKey());
            default -> 0;
        };
        log.info("Removed orphaned attribute key='{}' from {} {}(s), tenantId={}",
                event.getAttributeKey(), updated, event.getEntityType(), event.getTenantId());
    }
}
