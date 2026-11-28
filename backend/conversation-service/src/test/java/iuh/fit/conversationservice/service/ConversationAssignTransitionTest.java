package iuh.fit.conversationservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.dto.request.UpdateConversationStatusRequest;
import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.mapper.ConversationMapper;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.StateTrigger;
import iuh.fit.conversationservice.repository.ConversationOutboxRepository;
import iuh.fit.conversationservice.repository.ConversationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConversationAssignTransitionTest {

    @Mock
    private ConversationRepository conversationRepository;
    @Mock
    private ConversationOutboxRepository conversationOutboxRepository;
    @Mock
    private ConversationMapper conversationMapper;
    @Mock
    private ContactServiceClient contactServiceClient;
    @Mock
    private ConversationTransitionRecorder transitionRecorder;
    @Mock
    private ChatAwayMessageService chatAwayMessageService;
    @Spy
    private ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @InjectMocks
    private ConversationService conversationService;

    @BeforeEach
    void setUp() {
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(conversationMapper.toConversationDetailResponse(any())).thenReturn(new ConversationDetailResponse());
    }

    private Conversation conversation(ConversationStatus status, String assignee) {
        Conversation conversation = Conversation.builder()
                .id("conv-1")
                .tenantId("tenant-1")
                .status(status)
                .assignedAgentId(assignee)
                .unreadCount(0)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        when(conversationRepository.findById("conv-1")).thenReturn(Optional.of(conversation));
        return conversation;
    }

    @Test
    void assigningAnAgentRecordsTakeOverFromPreviousState() {
        Conversation conversation = conversation(ConversationStatus.PENDING_AGENT, null);

        conversationService.assignAgent("conv-1", "agent-1", null);

        verify(transitionRecorder).record(same(conversation), eq(ConversationStatus.PENDING_AGENT),
                isNull(), eq(StateTrigger.AGENT_TAKE_OVER), eq("manual_assign"));
    }

    @Test
    void unassigningRecordsReturnToQueueWithPreviousAssignee() {
        Conversation conversation = conversation(ConversationStatus.AGENT_HANDLED, "agent-1");

        conversationService.assignAgent("conv-1", null, null);

        verify(transitionRecorder).record(same(conversation), eq(ConversationStatus.AGENT_HANDLED),
                eq("agent-1"), eq(StateTrigger.AGENT_RETURN_TO_QUEUE), eq("manual_assign"));
    }

    @Test
    void handingOverToHumansRequestsAwayMessage() {
        conversation(ConversationStatus.BOT_HANDLED, null);

        conversationService.updateStatus("conv-1", new UpdateConversationStatusRequest(
                ConversationStatus.PENDING_AGENT, StateTrigger.LOW_AI_CONFIDENCE, "unanswerable"));

        verify(chatAwayMessageService).requestFor("conv-1");
    }

    @Test
    void resolvingDoesNotRequestAwayMessage() {
        conversation(ConversationStatus.AGENT_HANDLED, "agent-1");

        conversationService.updateStatus("conv-1", new UpdateConversationStatusRequest(
                ConversationStatus.RESOLVED, StateTrigger.AGENT_RESOLVE, null));

        verify(chatAwayMessageService, never()).requestFor(any());
    }
}
