package iuh.fit.conversationservice.model;

import jakarta.persistence.*;
import lombok.*;

/** Bộ đếm mã ticket theo workspace; tăng nguyên tử qua TicketCounterRepository.nextNumber. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "ticket_counters")
public class TicketCounter {

    @Id
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private String tenantId;

    @Column(name = "last_number", nullable = false)
    private long lastNumber;
}
