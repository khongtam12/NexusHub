package iuh.fit.taxonomyservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "attribute_definitions", indexes = {
        @Index(name = "idx_attrdef_tenant_entity", columnList = "tenant_id, entity_type")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_attrdef_tenant_entity_key", columnNames = {"tenant_id", "entity_type", "attr_key"})
})
public class AttributeDefinition {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false)
    private EntityType entityType;

    @Column(name = "attr_key", nullable = false)
    private String key;

    @Column(nullable = false)
    private String label;

    @Enumerated(EnumType.STRING)
    @Column(name = "data_type", nullable = false)
    private AttributeDataType dataType;

    @Column(name = "options_json", columnDefinition = "TEXT")
    private String optionsJson;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** null = dang active. Set khi "xoa" - archive thay vi xoa cung, giu nguyen gia tri
     * lich su tren contact/company (khong publish AttributeDefinitionDeletedEvent nua). */
    @Column(name = "archived_at")
    private LocalDateTime archivedAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now(ZoneOffset.UTC);
        this.updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }
}
