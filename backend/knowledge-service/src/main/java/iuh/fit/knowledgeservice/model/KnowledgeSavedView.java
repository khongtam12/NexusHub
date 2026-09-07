package iuh.fit.knowledgeservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

// Epic 1.8 -- khớp permission "knowledge:saved_views" đã có sẵn ở
// membership-service PermissionRegistry.
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "knowledge_saved_views", indexes = {
        @Index(name = "idx_ksavedview_tenant_owner", columnList = "tenant_id, owner_id")
})
public class KnowledgeSavedView {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "owner_id", nullable = false)
    private String ownerId;

    @Column(nullable = false)
    private String name;


    @Column(name = "filter_json", nullable = false, columnDefinition = "TEXT")
    private String filterJson;

    @Column(name = "is_shared", nullable = false)
    @Builder.Default
    private boolean shared = false;

    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
