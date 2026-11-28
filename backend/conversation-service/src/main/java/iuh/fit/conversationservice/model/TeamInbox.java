package iuh.fit.conversationservice.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString
@Entity
@Table(name = "team_inboxes")
public class TeamInbox {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(nullable = false)
    private String name;

    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "assignment_method", nullable = false)
    @Builder.Default
    private AssignmentMethod assignmentMethod = AssignmentMethod.MANUAL;

    @Column(name = "ignore_away_status", nullable = false)
    private boolean ignoreAwayStatus;

    @Column(name = "max_assignment_limit")
    private Integer maxAssignmentLimit;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault;

    @Column(name = "is_archived", nullable = false)
    private boolean isArchived;

    // Office Hours Configuration
    @Column(name = "office_hours_enabled")
    private boolean officeHoursEnabled;

    @Column(name = "working_days")
    private String workingDays;

    @Column(name = "start_time")
    private String startTime;

    @Column(name = "end_time")
    private String endTime;

    @Column(name = "timezone")
    private String timezone;

    @Column(name = "out_of_office_message", columnDefinition = "TEXT")
    private String outOfOfficeMessage;

    @Column(name = "away_message_enabled")
    private Boolean awayMessageEnabled;

    // Reply Time Configuration
    @Column(name = "reply_time_enabled")
    private boolean replyTimeEnabled;

    @Column(name = "expected_reply_time")
    private String expectedReplyTime;
    
    @Column(name = "self_assign_on_reply")
    @Builder.Default
    private Boolean selfAssignOnReply = true;

    @Column(name = "presence_enabled")
    @Builder.Default
    private Boolean presenceEnabled = true;


    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
    @OneToMany(mappedBy = "inbox", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    @ToString.Exclude
    private List<TeamInboxMember> members = new ArrayList<>();

    @OneToMany(mappedBy = "inbox", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    @ToString.Exclude
    private List<TeamInboxChannelMapping> channelMappings = new ArrayList<>();


    public void addMember(TeamInboxMember member) {
        members.add(member);
        member.setInbox(this);
    }
    public void removeMember(TeamInboxMember member) {
        members.remove(member);
        member.setInbox(null);
    }
    public void addChannelMapping(TeamInboxChannelMapping mapping) {
        channelMappings.add(mapping);
        mapping.setInbox(this);
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public TeamInbox(String id) {
        this.id = id;
    }
}
