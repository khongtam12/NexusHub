package iuh.fit.conversationservice.outbound.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "outbound_campaign_recipients",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_outbound_recipient_campaign_contact", columnNames = {"campaign_id", "contact_id"}),
                @UniqueConstraint(name = "uk_outbound_recipient_unsubscribe_token", columnNames = "unsubscribe_token")
        },
        indexes = {
                @Index(name = "idx_outbound_recipient_campaign_status", columnList = "campaign_id, status"),
                @Index(name = "idx_outbound_recipient_conversation", columnList = "conversation_id")
        })
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OutboundCampaignRecipient {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(length = 36, nullable = false, updatable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "campaign_id", nullable = false)
    private OutboundCampaign campaign;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "contact_id", nullable = false, length = 36)
    private String contactId;

    @Column(length = 255)
    private String address;

    @Column(name = "contact_name", length = 255)
    private String contactName;

    @Column(name = "contact_company", length = 255)
    private String contactCompany;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RecipientStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "skip_reason", length = 40)
    private RecipientSkipReason skipReason;

    @Column(length = 500)
    private String error;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_reason", length = 40)
    private RecipientFailureReason failureReason;

    @Column(name = "conversation_id", length = 36)
    private String conversationId;

    @Column(name = "unsubscribe_token", length = 64)
    private String unsubscribeToken;

    @Column(name = "dispatched_at")
    private Instant dispatchedAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "replied_at")
    private Instant repliedAt;

    @Column(name = "unsubscribed_at")
    private Instant unsubscribedAt;
}
