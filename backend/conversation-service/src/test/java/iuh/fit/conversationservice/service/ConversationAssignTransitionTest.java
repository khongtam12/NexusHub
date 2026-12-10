package iuh.fit.conversationservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.dto.request.UpdateConversationStatusRequest;
import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.mapper.ConversationMapper;
import iuh.fit.conversationservice.model.AssignmentMethod;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.StateTrigger;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.model.TeamInboxMember;
import iuh.fit.conversationservice.model.TeamInboxChannelMapping;
import iuh.fit.conversationservice.model.InboxRole;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.repository.ConversationOutboxRepository;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import iuh.fit.conversationservice.repository.TeamInboxMemberRepository;
import iuh.fit.conversationservice.repository.TeamInboxChannelMappingRepository;
import iuh.fit.conversationservice.strategy.AssignmentStrategy;
import iuh.fit.conversationservice.strategy.AssignmentStrategyFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
    @Mock
    private InboxAccessService inboxAccessService;
    @Mock
    private TeamInboxRepository teamInboxRepository;
    @Mock
    private TeamInboxMemberRepository teamInboxMemberRepository;
    @Mock
    private TeamInboxChannelMappingRepository teamInboxChannelMappingRepository;
    @Mock
    private AssignmentStrategyFactory assignmentStrategyFactory;
    @Mock
    private AssignmentStrategy assignmentStrategy;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private OfficeHoursEvaluator officeHoursEvaluator;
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
        when(conversationRepository.findByIdAndTenantIdForUpdate("conv-1", "tenant-1")).thenReturn(Optional.of(conversation));
        return conversation;
    }

    @Test
    void assigningAnAgentRecordsTakeOverFromPreviousState() {
        Conversation conversation = conversation(ConversationStatus.PENDING_AGENT, null);

        conversationService.assignAgent("tenant-1", "user-1", "conv-1", "agent-1", null);

        verify(transitionRecorder).record(same(conversation), eq(ConversationStatus.PENDING_AGENT),
                isNull(), eq(StateTrigger.AGENT_TAKE_OVER), eq("manual_assign"));
    }

    @Test
    void unassigningRecordsReturnToQueueWithPreviousAssignee() {
        Conversation conversation = conversation(ConversationStatus.AGENT_HANDLED, "agent-1");

        conversationService.assignAgent("tenant-1", "user-1", "conv-1", null, null);

        verify(transitionRecorder).record(same(conversation), eq(ConversationStatus.AGENT_HANDLED),
                eq("agent-1"), eq(StateTrigger.AGENT_RETURN_TO_QUEUE), eq("manual_assign"));
    }

    @Test
    void unassigningResolvedConversationKeepsItResolved() {
        Conversation conversation = conversation(ConversationStatus.RESOLVED, "agent-1");

        conversationService.assignAgent("tenant-1", "user-1", "conv-1", null, null);

        assertThat(conversation.getStatus()).isEqualTo(ConversationStatus.RESOLVED);
        assertThat(conversation.getAssignedAgentId()).isNull();
    }

    @Test
    void assigningTeammateOutsideTheInboxIsRejected() {
        Conversation conversation = conversation(ConversationStatus.PENDING_AGENT, null);
        conversation.setInbox(TeamInbox.builder().id("inbox-1").build());
        when(inboxAccessService.isInboxMember("inbox-1", "agent-2")).thenReturn(false);
        when(inboxAccessService.resolve("tenant-1", "user-1"))
                .thenReturn(new InboxAccessService.Requester("agent-1", false));

        assertThatThrownBy(() -> conversationService.assignAgent("tenant-1", "user-1", "conv-1", "agent-2", null))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AGENT_NOT_IN_INBOX);
        verify(conversationRepository, never()).save(any());
    }

    @Test
    void adminCanTakeOverConversationOutsideTheirInboxes() {
        Conversation conversation = conversation(ConversationStatus.PENDING_AGENT, null);
        conversation.setInbox(TeamInbox.builder().id("inbox-1").build());
        when(inboxAccessService.isInboxMember("inbox-1", "admin-1")).thenReturn(false);
        when(inboxAccessService.resolve("tenant-1", "user-1"))
                .thenReturn(new InboxAccessService.Requester("admin-1", true));

        conversationService.assignAgent("tenant-1", "user-1", "conv-1", "admin-1", null);

        assertThat(conversation.getAssignedAgentId()).isEqualTo("admin-1");
        assertThat(conversation.getStatus()).isEqualTo(ConversationStatus.AGENT_HANDLED);
    }

    @Test
    void conversationFromAnotherTenantIsNotFound() {
        conversation(ConversationStatus.PENDING_AGENT, null);

        assertThatThrownBy(() -> conversationService.assignAgent("tenant-2", "user-1", "conv-1", "agent-1", null))
                .isInstanceOf(AppException.class);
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

    @Test
    void handoffStaysHumanWhenFlagIsOffAndOnlyStaffCanReturnItToFin() {
        Conversation conversation = conversation(ConversationStatus.BOT_HANDLED, null);

        assertThat(conversationService.recordAiHandoff("tenant-1", "conv-1", "unanswerable")).isTrue();
        assertThat(conversation.getStatus()).isEqualTo(ConversationStatus.PENDING_AGENT);
        assertThat(conversation.hasHumanHandoff()).isTrue();
        assertThat(conversationService.recordAiHandoff("tenant-1", "conv-1", "duplicate")).isFalse();
        verifyNoInteractions(eventPublisher, assignmentStrategyFactory);

        var automatic = new UpdateConversationStatusRequest(
                ConversationStatus.BOT_HANDLED, StateTrigger.CUSTOMER_NEW_MESSAGE, null);
        var explicit = new UpdateConversationStatusRequest(
                ConversationStatus.BOT_HANDLED, StateTrigger.AGENT_RETURN_TO_BOT, null);
        assertThatThrownBy(() -> conversationService.updateStatus("conv-1", automatic))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> conversationService.updateStatus("conv-1", explicit))
                .isInstanceOf(AppException.class);
        conversationService.updateStatusAsAgent("tenant-1", "conv-1", explicit);
        assertThat(conversation.getStatus()).isEqualTo(ConversationStatus.BOT_HANDLED);
        assertThat(conversation.hasHumanHandoff()).isFalse();
    }

    @Test
    void handoffDoesNotReplaceAnAgentThatAlreadyTookOver() {
        Conversation conversation = conversation(ConversationStatus.AGENT_HANDLED, "agent-1");
        assertThat(conversationService.recordAiHandoff("tenant-1", "conv-1", "unanswerable")).isFalse();
        assertThat(conversation.getAssignedAgentId()).isEqualTo("agent-1");
        verifyNoInteractions(eventPublisher);
        verify(conversationRepository, never()).save(any());
    }

    @Test
    void handoffFallsBackToTenantDefaultInsteadOfAnotherTenantsChannelMapping() {
        ReflectionTestUtils.setField(conversationService, "aiHandoffAutoAssignmentEnabled", true);
        Conversation conversation = conversation(ConversationStatus.BOT_HANDLED, null);
        conversation.setChannelId("channel-1");
        TeamInbox otherTenant = TeamInbox.builder().id("outside").tenantId("tenant-2").build();
        TeamInbox fallback = inbox(AssignmentMethod.ROUND_ROBIN);
        when(teamInboxChannelMappingRepository.findByTenantIdAndChannelIdOrderByCreatedAtDescIdAsc("tenant-1", "channel-1"))
                .thenReturn(List.of(TeamInboxChannelMapping.builder().inbox(otherTenant).build()));
        when(teamInboxRepository.findByTenantIdAndIsDefaultTrue("tenant-1")).thenReturn(Optional.of(fallback));

        assertThat(conversationService.recordAiHandoff("tenant-1", "conv-1", "unanswerable")).isTrue();
        assertThat(conversation.getInbox()).isSameAs(fallback);
        verify(eventPublisher).publishEvent(new AiHandoffAssignmentListener.Requested(
                "tenant-1", "conv-1", "inbox-1", conversation.getHumanHandoffToken()));
    }

    @Test
    void handoffAutoAssignUsesTheInboxStrategyAndPublishesAssigneeEvent() {
        Conversation conversation = queuedHandoff(AssignmentMethod.BALANCED);
        when(assignmentStrategyFactory.getStrategy(AssignmentMethod.BALANCED)).thenReturn(assignmentStrategy);
        when(assignmentStrategy.selectAgent(conversation.getInbox(), conversation)).thenReturn(Optional.of("agent-2"));
        when(teamInboxMemberRepository.findByInboxIdAndMemberId("inbox-1", "agent-2"))
                .thenReturn(Optional.of(TeamInboxMember.builder().roleInInbox(InboxRole.AGENT).build()));

        conversationService.assignAiHandoffIfPending(assignmentRequest());

        assertThat(conversation.getStatus()).isEqualTo(ConversationStatus.AGENT_HANDLED);
        assertThat(conversation.getAssignedAgentId()).isEqualTo("agent-2");
        verify(transitionRecorder).record(same(conversation), eq(ConversationStatus.PENDING_AGENT),
                isNull(), eq(StateTrigger.AGENT_TAKE_OVER), eq("ai_handoff_auto_assign"));
        var event = ArgumentCaptor.forClass(iuh.fit.conversationservice.model.ConversationOutboxEvent.class);
        verify(conversationOutboxRepository).save(event.capture());
        assertThat(event.getValue().getPayload()).contains("assignee.changed", "agent-2", "AGENT_HANDLED");
    }

    @Test
    void queuedHandoffSkipsAssignmentAfterTakeoverOrWhenInboxChanged() {
        Conversation conversation = queuedHandoff(AssignmentMethod.BALANCED);
        conversation.setAssignedAgentId("agent-manual");
        conversationService.assignAiHandoffIfPending(assignmentRequest());
        assertThat(conversation.getAssignedAgentId()).isEqualTo("agent-manual");

        conversation.setAssignedAgentId(null);
        conversation.setInbox(TeamInbox.builder().id("inbox-2").tenantId("tenant-1").build());
        conversationService.assignAiHandoffIfPending(assignmentRequest());
        verifyNoInteractions(assignmentStrategyFactory, conversationOutboxRepository);
    }

    @Test
    void queuedHandoffStaysUnassignedWithoutAnEligibleAgent() {
        Conversation conversation = queuedHandoff(AssignmentMethod.ROUND_ROBIN);
        when(assignmentStrategyFactory.getStrategy(AssignmentMethod.ROUND_ROBIN)).thenReturn(assignmentStrategy);
        when(assignmentStrategy.selectAgent(conversation.getInbox(), conversation)).thenReturn(Optional.empty());

        conversationService.assignAiHandoffIfPending(assignmentRequest());

        assertThat(conversation.getStatus()).isEqualTo(ConversationStatus.PENDING_AGENT);
        assertThat(conversation.getAssignedAgentId()).isNull();
        verifyNoInteractions(conversationOutboxRepository);
    }

    @Test
    void queuedEventCannotClaimALaterHandoffEvenInTheSameInbox() {
        Conversation conversation = queuedHandoff(AssignmentMethod.BALANCED);
        conversation.setHumanHandoffToken("handoff-2");

        conversationService.assignAiHandoffIfPending(assignmentRequest());

        assertThat(conversation.getAssignedAgentId()).isNull();
        verifyNoInteractions(assignmentStrategyFactory, conversationOutboxRepository);
    }

    @Test
    void queuedHandoffSkipsManualAndOutsideOfficeHoursInboxes() {
        Conversation conversation = queuedHandoff(AssignmentMethod.MANUAL);
        conversationService.assignAiHandoffIfPending(assignmentRequest());
        conversation.getInbox().setAssignmentMethod(AssignmentMethod.BALANCED);
        when(officeHoursEvaluator.isOutsideOfficeHours(same(conversation.getInbox()), any())).thenReturn(true);
        conversationService.assignAiHandoffIfPending(assignmentRequest());

        assertThat(conversation.getStatus()).isEqualTo(ConversationStatus.PENDING_AGENT);
        verifyNoInteractions(assignmentStrategyFactory, conversationOutboxRepository);
    }

    private Conversation queuedHandoff(AssignmentMethod method) {
        var conversation = conversation(ConversationStatus.PENDING_AGENT, null);
        conversation.setHumanHandoffToken("handoff-1");
        TeamInbox inbox = inbox(method);
        conversation.setInbox(inbox);
        when(teamInboxRepository.findByIdAndTenantIdForUpdate("inbox-1", "tenant-1")).thenReturn(Optional.of(inbox));
        return conversation;
    }

    private TeamInbox inbox(AssignmentMethod method) {
        return TeamInbox.builder().id("inbox-1").tenantId("tenant-1").assignmentMethod(method).build();
    }

    private AiHandoffAssignmentListener.Requested assignmentRequest() {
        return new AiHandoffAssignmentListener.Requested("tenant-1", "conv-1", "inbox-1", "handoff-1");
    }
}
