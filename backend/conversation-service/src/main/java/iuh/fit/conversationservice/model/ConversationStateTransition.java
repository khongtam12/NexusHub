package iuh.fit.conversationservice.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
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
@Entity
@Table(name = "conversation_state_transitions")
public class ConversationStateTransition {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conversation_id", nullable = false)
    @JsonIgnore
    @ToString.Exclude
    private Conversation conversation;

    @Enumerated(EnumType.STRING)
    private ConversationStatus fromStatus;

    @Enumerated(EnumType.STRING)
    private ConversationStatus toStatus;

    @Enumerated(EnumType.STRING)
    private StateTrigger trigger;

    private String assigneeId;
    private String triggeredByUserId;
    private String triggerDetail;
    private String reason;
    private LocalDateTime timestamp;

    @OneToMany(mappedBy = "stateTransition", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<ConversationAssignment> assignments = new ArrayList<>();
}
