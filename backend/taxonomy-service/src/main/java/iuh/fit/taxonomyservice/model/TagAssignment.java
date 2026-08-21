package iuh.fit.taxonomyservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "tag_assignments", indexes = {
        @Index(name = "idx_tagassign_lookup", columnList = "tenant_id, entity_type, entity_id")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_tagassign_unique", columnNames = {"tag_id", "entity_type", "entity_id"})
})
public class TagAssignment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "tag_id", nullable = false)
    private String tagId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false)
    private EntityType entityType;

    @Column(name = "entity_id", nullable = false)
    private String entityId;

    @Column(name = "created_by")
    private String createdBy;

    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
