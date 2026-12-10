package iuh.fit.conversationservice.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.Comparator;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString
@Entity
@Table(
        name = "team_inbox_members",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = {"inbox_id", "member_id"})
        }
)
public class TeamInboxMember {
    public static final Comparator<TeamInboxMember> ROUND_ROBIN_ORDER = Comparator
            .comparingInt((TeamInboxMember member) ->
                    member.getRoundRobinOrder() == null ? 0 : member.getRoundRobinOrder())
            .thenComparing(TeamInboxMember::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(TeamInboxMember::getMemberId);

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "inbox_id", nullable = false)
    @JsonIgnore
    @ToString.Exclude
    private TeamInbox inbox;


    @Column(name = "member_id", nullable = false)
    private String memberId;

    @Enumerated(EnumType.STRING)
    @Column(name = "role_in_inbox", nullable = false)
    @Builder.Default
    @JsonIgnore
    private InboxRole roleInInbox = InboxRole.AGENT;


    @Column(name = "round_robin_order")
    private Integer roundRobinOrder;

    @Column(name = "is_primary", nullable = false)
    private boolean isPrimary;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
