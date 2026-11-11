package iuh.fit.conversationservice.outbound.model;

import iuh.fit.conversationservice.model.TeamInbox;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.Optional;

@Entity
@Table(name = "outbound_campaigns", indexes = {
        @Index(name = "idx_outbound_campaign_tenant_status", columnList = "tenant_id, status"),
        @Index(name = "idx_outbound_campaign_status_scheduled", columnList = "status, scheduled_at")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OutboundCampaign {

    public static final String SENDER_PREFIX = "system:campaign:";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CampaignChannel channel;

    @Column(name = "channel_id", nullable = false, length = 36)
    private String channelId;

    @Column(name = "segment_id", nullable = false, length = 36)
    private String segmentId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reply_inbox_id")
    private TeamInbox replyInbox;

    @Column(length = 255)
    private String subject;

    @Column(columnDefinition = "TEXT")
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CampaignStatus status;

    @Column(name = "scheduled_at")
    private Instant scheduledAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private int version;

    public String senderId() {
        return SENDER_PREFIX + id;
    }

    public static Optional<String> campaignIdFromSender(String senderId) {
        if (senderId == null || !senderId.startsWith(SENDER_PREFIX)) {
            return Optional.empty();
        }
        String campaignId = senderId.substring(SENDER_PREFIX.length());
        return campaignId.isBlank() ? Optional.empty() : Optional.of(campaignId);
    }
}
