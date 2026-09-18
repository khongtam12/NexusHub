package iuh.fit.conversationservice.model;

import iuh.fit.conversationservice.dto.common.EmailTemplateAttachmentDto;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "email_templates")
public class EmailTemplate {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false,updatable = false,length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(nullable = false)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "language", length = 10)
    private String language;

    @Column(nullable = false)
    private String subject;

    @Column(name = "body_html", columnDefinition = "TEXT")
    private String bodyHtml;

    @Column(name = "body_text", columnDefinition = "TEXT")
    private String bodyText;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "variables_schema", columnDefinition = "jsonb")
    private Map<String, Object> variablesSchema;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean active = true;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "attachments", columnDefinition = "jsonb")
    @Builder.Default
    private List<EmailTemplateAttachmentDto> attachments = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "template_type", nullable = false)
    private EmailTemplateType templateType;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_context")
    private AutoReplyTriggerType triggerContext;

    @OneToMany(mappedBy = "template", fetch = FetchType.LAZY)
    @Builder.Default
    private List<EmailAutoReplyRule> autoReplyRules = new ArrayList<>();

    @OneToMany(mappedBy = "template", fetch = FetchType.LAZY)
    @Builder.Default
    private List<EmailAutoReplyLog> autoReplyLogs = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
