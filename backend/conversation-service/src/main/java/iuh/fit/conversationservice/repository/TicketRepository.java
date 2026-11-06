package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.Ticket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TicketRepository extends JpaRepository<Ticket, String> {

    Optional<Ticket> findByConversationId(String conversationId);

    Optional<Ticket> findByIdAndTenantId(String id, String tenantId);

    boolean existsByTypeId(String typeId);
}
