package iuh.fit.conversationservice.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.client.ChannelClient;
import iuh.fit.conversationservice.client.FinRoutingClient;
import iuh.fit.conversationservice.client.MembershipClient;
import iuh.fit.conversationservice.dto.event.EmailAttachmentDto;
import iuh.fit.conversationservice.dto.event.EmailInboundEvent;
import iuh.fit.conversationservice.dto.request.EmailReplyRequest;
import iuh.fit.conversationservice.dto.response.*;
import iuh.fit.conversationservice.dto.request.ConversationRequest;
import iuh.fit.conversationservice.dto.request.UpdateConversationStatusRequest;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.mapper.ConversationMapper;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.*;
import iuh.fit.conversationservice.strategy.AssignmentStrategyFactory;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ConversationService {

        private static final int MAX_RECENT_CONVERSATIONS_PAGE_SIZE = 20;

        private static final Map<ConversationStatus, Set<ConversationStatus>> ALLOWED_STATUS_TRANSITIONS = Map.of(
                        ConversationStatus.BOT_HANDLED,
                        Set.of(ConversationStatus.PENDING_AGENT, ConversationStatus.RESOLVED),
                        ConversationStatus.PENDING_AGENT,
                        Set.of(ConversationStatus.BOT_HANDLED, ConversationStatus.AGENT_HANDLED,
                                        ConversationStatus.RESOLVED),
                        ConversationStatus.AGENT_HANDLED,
                        Set.of(ConversationStatus.PENDING_AGENT, ConversationStatus.RESOLVED),
                        ConversationStatus.RESOLVED,
                        Set.of(ConversationStatus.AGENT_HANDLED, ConversationStatus.PENDING_AGENT));

        private final ConversationRepository conversationRepository;
        private final ConversationMapper conversationMapper;
        private final ContactServiceClient contactServiceClient;
        private final ChannelClient channelClient;
        private final FinRoutingClient finRoutingClient;
        private final TeamInboxRepository teamInboxRepository;
        private final TeamInboxChannelMappingRepository teamInboxChannelMappingRepository;
        private static final String CONVERSATION_REALTIME_TOPIC = "conversation:realtime-topic";
        private final ConversationOutboxRepository conversationOutboxRepository;
        private final TeamInboxMemberRepository teamInboxMemberRepository;
        private final InboxAccessService inboxAccessService;
        private final ObjectMapper objectMapper;
        private final AssignmentStrategyFactory assignmentStrategyFactory;
        private final PlanEntitlementGuard planEntitlementGuard;
        private final ConversationMentionRepository conversationMentionRepository;
        private final StringRedisTemplate redisTemplate;
        @Value("${app.conversation.reopen-threshold-hours:24}")
        private int reopenThresholdHours;
        @Value("${app.outbound.reply-window-days:7}")
        private int outboundReplyWindowDays;
        private final MembershipClient membershipClient;
        private final ConversationTransitionRecorder transitionRecorder;
        private final ChatAwayMessageService chatAwayMessageService;
        private final OfficeHoursEvaluator officeHoursEvaluator;
        private final ApplicationEventPublisher eventPublisher;
        @Value("${app.fin.handoff-auto-assignment.enabled:false}")
        private boolean aiHandoffAutoAssignmentEnabled;

        @Transactional
        public ConversationDetailResponse createConversation(ConversationRequest rq) throws JsonProcessingException {
                LocalDateTime now = LocalDateTime.now();

                boolean hasAgent = rq.getAssignedAgentId() != null && !rq.getAssignedAgentId().trim().isEmpty();
                ConversationStatus initialStatus = hasAgent ? ConversationStatus.AGENT_HANDLED
                                : ConversationStatus.PENDING_AGENT;
                StateTrigger trigger = hasAgent ? StateTrigger.AGENT_TAKE_OVER : StateTrigger.CUSTOMER_NEW_MESSAGE;

                Conversation conversation = Conversation.builder()
                                .tenantId(resolveTenantIdOfContact(rq.getContactId()))
                                .contactId(rq.getContactId())
                                .channelType(rq.getChannelType())
                                .channelId(rq.getChannelId())
                                .status(initialStatus)
                                .assignedAgentId(hasAgent ? rq.getAssignedAgentId() : null)
                                .createdAt(now)
                                .updatedAt(now)
                                .isSpam(false)
                                .build();

                ConversationStateTransition transition = ConversationStateTransition.builder()
                                .conversation(conversation)
                                .fromStatus(null)
                                .toStatus(initialStatus)
                                .assigneeId(hasAgent ? rq.getAssignedAgentId() : null)
                                .trigger(trigger)
                                .reason("Khoi tao cuoc hoi thoai moi")
                                .timestamp(now)
                                .build();

                if (hasAgent) {
                        ConversationAssignment assignment = ConversationAssignment.builder()
                                        .stateTransition(transition)
                                        .agentId(rq.getAssignedAgentId())
                                        .status(AssignmentStatus.ACTIVE)
                                        .assignedAt(now)
                                        .reason("Gan Agent truc tiep khi khoi tao")
                                        .build();

                        transition.getAssignments().add(assignment);
                }

                conversation.getStateTransitions().add(transition);

                Conversation saved = conversationRepository.save(conversation);
                transitionRecorder.trackCascaded(saved, transition, null);
                Map<String, Object> data = new HashMap<>();
                data.put("eventName", "conversation.created");
                data.put("conversationId", saved.getId());
                data.put("contactId", saved.getContactId());
                data.put("channelType", saved.getChannelType());
                data.put("inboxId", saved.getInbox() != null ? saved.getInbox().getId() : null);
                data.put("status", saved.getStatus() != null ? saved.getStatus().name() : null);

                Map<String, Object> event = new HashMap<>();
                event.put("type", "conversation.created");
                event.put("scope", "conversation");
                event.put("scopeId", saved.getId());
                event.put("workspaceId", saved.getTenantId());
                event.put("timestamp", Instant.now().toString());
                event.put("data", data);

                conversationOutboxRepository.save(
                                ConversationOutboxEvent.builder()
                                                .tenantId(saved.getTenantId())
                                                .aggregateType("conversation")
                                                .aggregateId(saved.getId())
                                                .workspaceId(saved.getTenantId())
                                                .eventType("conversation.created")
                                                .exchange("redis")
                                                .routingKey("conversation:realtime-topic")
                                                .payload(objectMapper.writeValueAsString(event))
                                                .status(ConversationOutboxStatus.PENDING)
                                                .attempts(0)
                                                .maxAttempts(5)
                                                .createdAt(LocalDateTime.now())
                                                .nextRetryAt(LocalDateTime.now())
                                                .build());

                Map<String, ContactResponse> contactMap = fetchContactMap(
                                saved.getContactId() == null ? Set.of() : Set.of(saved.getContactId()));
                return enrichConversationDetailResponse(saved, contactMap);
        }

        public ConversationDetailResponse getConversationById(String conversationId) {
                Conversation conversation = conversationRepository.findById(conversationId)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));

                Map<String, ContactResponse> contactMap = fetchContactMap(
                                conversation.getContactId() == null ? Set.of() : Set.of(conversation.getContactId()));
                return enrichConversationDetailResponse(conversation, contactMap);
        }

        public ConversationDetailResponse getConversationById(String conversationId, String tenantId) {
                if (tenantId == null || tenantId.isBlank()) {
                        return getConversationById(conversationId);
                }
                Conversation conversation = conversationRepository.findByIdAndTenantId(conversationId, tenantId)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));

                Map<String, ContactResponse> contactMap = fetchContactMap(
                                conversation.getContactId() == null ? Set.of() : Set.of(conversation.getContactId()));
                return enrichConversationDetailResponse(conversation, contactMap);
        }

        public ConversationChannelSendabilityResponse getConversationChannelSendability(String conversationId) {
                Conversation conversation = conversationRepository.findById(conversationId)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));

                if (conversation.getChannelType() == null || "EMAIL".equalsIgnoreCase(conversation.getChannelType())) {
                        return ConversationChannelSendabilityResponse.builder()
                                        .conversationId(conversationId)
                                        .canSend(true)
                                        .status("ACTIVE")
                                        .build();
                }

                if (conversation.getChannelId() == null || conversation.getChannelId().isBlank()) {
                        return ConversationChannelSendabilityResponse.builder()
                                        .conversationId(conversationId)
                                        .canSend(true)
                                        .status("UNKNOWN")
                                        .build();
                }

                ChannelStatusResponse status = channelClient.getChannelStatus(conversation.getChannelId()).getBody();
                if (status == null) {
                        return ConversationChannelSendabilityResponse.builder()
                                        .conversationId(conversationId)
                                        .canSend(false)
                                        .status("MISSING")
                                        .reason("Channel is missing")
                                        .build();
                }

                return ConversationChannelSendabilityResponse.builder()
                                .conversationId(conversationId)
                                .canSend(Boolean.TRUE.equals(status.getCanSend()))
                                .status(status.getStatus())
                                .reason(status.getReason())
                                .build();
        }

        // Tenant cua conversation khong den tu request (client khong duoc tin cay de tu
        // khai) ma
        // suy ra tu contact so huu no - contact-service la nguon su that duy nhat cho
        // tenant_id.
        private String resolveTenantIdOfContact(String contactId) {
                if (contactId == null || contactId.isBlank()) {
                        return null;
                }
                Map<String, ContactResponse> contactMap = fetchContactMap(Set.of(contactId));
                ContactResponse contact = contactMap.get(contactId);
                return contact == null ? null : contact.getTenantId();
        }

        @Transactional
        public ConversationDetailResponse updateStatus(String conversationId, UpdateConversationStatusRequest rq) {
                Conversation conversation = conversationRepository.findById(conversationId)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));
                return statusResponse(
                                applyStatus(conversation, rq.getToStatus(), rq.getTrigger(), rq.getReason(), false));
        }

        @Transactional
        public ConversationDetailResponse updateStatusAsAgent(String tenantId, String conversationId,
                        UpdateConversationStatusRequest rq) {
                Conversation conversation = conversationRepository
                                .findByIdAndTenantIdForUpdate(conversationId, tenantId)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));
                return statusResponse(
                                applyStatus(conversation, rq.getToStatus(), rq.getTrigger(), rq.getReason(), true));
        }

        private ConversationDetailResponse statusResponse(Conversation saved) {
                Map<String, ContactResponse> contactMap = fetchContactMap(
                                saved.getContactId() == null ? Set.of() : Set.of(saved.getContactId()));
                return enrichConversationDetailResponse(saved, contactMap);
        }

        @Transactional
        public boolean recordAiHandoff(String tenantId, String conversationId, String reason) {
                Conversation conversation = conversationRepository
                                .findByIdAndTenantIdForUpdate(conversationId, tenantId)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));
                if (conversation.getStatus() != ConversationStatus.BOT_HANDLED
                                || conversation.hasHumanHandoff() || hasAssignee(conversation)
                                || Boolean.TRUE.equals(conversation.getIsSpam())) {
                        return false;
                }

                boolean autoAssign = aiHandoffAutoAssignmentEnabled;
                if (autoAssign) {
                        conversation.setInbox(resolveHandoffInbox(conversation));
                }
                Conversation saved = applyStatus(conversation, ConversationStatus.PENDING_AGENT,
                                StateTrigger.LOW_AI_CONFIDENCE, reason, false);
                if (autoAssign && saved.getInbox() != null) {
                        eventPublisher.publishEvent(new AiHandoffAssignmentListener.Requested(
                                        tenantId, conversationId, saved.getInbox().getId(),
                                        saved.getHumanHandoffToken()));
                } else {
                        logHandoffAssignment(autoAssign ? "no_inbox" : "disabled", tenantId, conversationId);
                }
                return true;
        }

        private Conversation applyStatus(Conversation conversation, ConversationStatus toStatus,
                        StateTrigger trigger, String reason, boolean staffAction) {
                ConversationStatus fromStatus = conversation.getStatus();

                if (toStatus == null || fromStatus == toStatus
                                || !ALLOWED_STATUS_TRANSITIONS.getOrDefault(fromStatus, Set.of()).contains(toStatus)
                                || (toStatus == ConversationStatus.BOT_HANDLED
                                                && (hasAssignee(conversation)
                                                                || (conversation.hasHumanHandoff()
                                                                                && !(staffAction && trigger == StateTrigger.AGENT_RETURN_TO_BOT))))
                                || (toStatus == ConversationStatus.PENDING_AGENT
                                                && trigger == StateTrigger.LOW_AI_CONFIDENCE
                                                && (fromStatus != ConversationStatus.BOT_HANDLED
                                                                || hasAssignee(conversation)))) {
                        throw new AppException(ErrorCode.INVALID_STATUS_TRANSITION);
                }

                LocalDateTime now = LocalDateTime.now();

                ConversationStateTransition transition = ConversationStateTransition.builder()
                                .conversation(conversation)
                                .fromStatus(fromStatus)
                                .toStatus(toStatus)
                                .assigneeId(conversation.getAssignedAgentId())
                                .trigger(trigger)
                                .reason(reason)
                                .timestamp(now)
                                .build();

                conversation.getStateTransitions().add(transition);
                conversation.setStatus(toStatus);
                conversation.setUpdatedAt(now);
                if (toStatus == ConversationStatus.PENDING_AGENT) {
                        conversation.setLastHandoffAt(now);
                        if (trigger == StateTrigger.LOW_AI_CONFIDENCE) {
                                conversation.setHumanHandoffToken(UUID.randomUUID().toString());
                        }
                }

                if (toStatus == ConversationStatus.RESOLVED) {
                        conversation.setClosedAt(now);
                        conversation.setUnreadCount(0);
                } else {
                        conversation.setClosedAt(null);
                }
                if (toStatus == ConversationStatus.RESOLVED || toStatus == ConversationStatus.BOT_HANDLED) {
                        conversation.setHumanHandoffToken(null);
                }
                Conversation saved = conversationRepository.save(conversation);
                transitionRecorder.trackCascaded(saved, transition, saved.getAssignedAgentId());
                if (toStatus == ConversationStatus.PENDING_AGENT) {
                        chatAwayMessageService.requestFor(saved.getId());
                }

                Map<String, Object> eventPayload = new HashMap<>();
                eventPayload.put("eventName", "status.changed");
                eventPayload.putAll(buildConversationSummaryPayload(saved));
                Map<String, Object> realtimeEvent = new HashMap<>();
                realtimeEvent.put("type", "conversation.updated");
                realtimeEvent.put("scope", "conversation");
                realtimeEvent.put("scopeId", saved.getId());
                realtimeEvent.put("workspaceId", saved.getTenantId());
                realtimeEvent.put("timestamp", Instant.now().toString());
                realtimeEvent.put("data", eventPayload);
                try {
                        String payloadJson = objectMapper.writeValueAsString(realtimeEvent);
                        ConversationOutboxEvent outboxEvent = ConversationOutboxEvent.builder()
                                        .tenantId(saved.getTenantId())
                                        .aggregateType("conversation")
                                        .aggregateId(saved.getId())
                                        .workspaceId(saved.getTenantId())
                                        .eventType("conversation.updated")
                                        .exchange("redis")
                                        .routingKey(CONVERSATION_REALTIME_TOPIC)
                                        .payload(payloadJson)
                                        .status(ConversationOutboxStatus.PENDING)
                                        .attempts(0)
                                        .maxAttempts(5)
                                        .createdAt(now)
                                        .nextRetryAt(now)
                                        .build();
                        conversationOutboxRepository.save(outboxEvent);
                } catch (Exception e) {
                        log.error("Failed to publish conversation status change event", e);
                }

                return saved;
        }

        private TeamInbox resolveHandoffInbox(Conversation conversation) {
                String tenantId = conversation.getTenantId();
                if (isActiveTenantInbox(conversation.getInbox(), tenantId)) {
                        return conversation.getInbox();
                }
                Optional<TeamInbox> mapped = Optional.empty();
                if (conversation.getChannelId() != null && !conversation.getChannelId().isBlank()) {
                        mapped = teamInboxChannelMappingRepository
                                        .findByTenantIdAndChannelIdOrderByCreatedAtDescIdAsc(tenantId,
                                                        conversation.getChannelId())
                                        .stream()
                                        .map(TeamInboxChannelMapping::getInbox)
                                        .filter(inbox -> isActiveTenantInbox(inbox, tenantId))
                                        .findFirst();
                }
                return mapped.orElseGet(() -> teamInboxRepository.findByTenantIdAndIsDefaultTrue(tenantId)
                                .filter(inbox -> isActiveTenantInbox(inbox, tenantId)).orElse(null));
        }

        private static boolean isActiveTenantInbox(TeamInbox inbox, String tenantId) {
                return inbox != null && !inbox.isArchived() && Objects.equals(tenantId, inbox.getTenantId());
        }

        private static boolean hasAssignee(Conversation conversation) {
                return conversation.getAssignedAgentId() != null && !conversation.getAssignedAgentId().isBlank();
        }

        private static void logHandoffAssignment(String outcome, String tenantId, String conversationId) {
                log.info("ai_handoff_assignment outcome={} tenantId={} conversationId={}",
                                outcome, tenantId, conversationId);
        }

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void assignAiHandoffIfPending(AiHandoffAssignmentListener.Requested request) {
                String tenantId = request.tenantId();
                String conversationId = request.conversationId();
                Conversation conversation = conversationRepository
                                .findByIdAndTenantIdForUpdate(conversationId, tenantId)
                                .orElse(null);
                if (conversation != null && hasAssignee(conversation)) {
                        logHandoffAssignment("already_assigned", tenantId, conversationId);
                        return;
                }
                if (conversation == null || conversation.getStatus() != ConversationStatus.PENDING_AGENT
                                || !conversation.hasHumanHandoff()
                                || !Objects.equals(conversation.getHumanHandoffToken(), request.handoffToken())
                                || Boolean.TRUE.equals(conversation.getIsSpam())) {
                        logHandoffAssignment("no_longer_pending", tenantId, conversationId);
                        return;
                }
                if (conversation.getInbox() == null || !request.inboxId().equals(conversation.getInbox().getId())) {
                        logHandoffAssignment("inbox_changed", tenantId, conversationId);
                        return;
                }
                // Serialize selection for simultaneous AI handoffs to the same inbox capacity
                // pool.
                TeamInbox inbox = teamInboxRepository.findByIdAndTenantIdForUpdate(request.inboxId(), tenantId)
                                .filter(candidate -> isActiveTenantInbox(candidate, tenantId)).orElse(null);
                if (inbox == null) {
                        logHandoffAssignment("no_inbox", tenantId, conversationId);
                        return;
                }
                AssignmentMethod method = inbox.getAssignmentMethod();
                if (method == null || method == AssignmentMethod.MANUAL) {
                        logHandoffAssignment("manual", tenantId, conversationId);
                        return;
                }
                if (!planEntitlementGuard.hasAssignmentMethodFeature(tenantId, method)) {
                        log.info("AI handoff assignment method={} not entitled for tenant={}, falling back to MANUAL",
                                        method, tenantId);
                        logHandoffAssignment("plan_fallback_manual", tenantId, conversationId);
                        return;
                }
                if (officeHoursEvaluator.isOutsideOfficeHours(inbox, Instant.now())) {
                        logHandoffAssignment("outside_hours", tenantId, conversationId);
                        return;
                }
                String agentId = assignmentStrategyFactory.getStrategy(method).selectAgent(inbox, conversation)
                                .filter(agent -> teamInboxMemberRepository
                                                .findByInboxIdAndMemberId(inbox.getId(), agent)
                                                .filter(member -> InboxRole.AGENT.equals(member.getRoleInInbox()))
                                                .isPresent())
                                .orElse(null);
                if (agentId == null) {
                        logHandoffAssignment("no_eligible_agent", tenantId, conversationId);
                        return;
                }

                conversation.setAssignedAgentId(agentId);
                conversation.setStatus(ConversationStatus.AGENT_HANDLED);
                conversation.setUpdatedAt(LocalDateTime.now());
                Conversation saved = conversationRepository.save(conversation);
                transitionRecorder.record(saved, ConversationStatus.PENDING_AGENT, null,
                                StateTrigger.AGENT_TAKE_OVER, "ai_handoff_auto_assign");
                publishAssigneeChanged(saved, null);
                logHandoffAssignment("assigned", tenantId, conversationId);
        }

        private Map<String, ContactResponse> fetchContactMap(Set<String> contactIds) {
                try {
                        return contactServiceClient.getContactsByIds(contactIds);
                } catch (Exception e) {
                        log.warn("Could not fetch {} contacts from contact-service, falling back to placeholder names: {}",
                                        contactIds.size(), e.getMessage());
                        return Map.of();
                }
        }

        public List<ConversationListResponse> getAllConversationsByAgentId(String agentId) {
                List<Conversation> conversations = conversationRepository.findByAssignedAgentId(agentId);
                Set<String> contactIds = conversations.stream()
                                .map(Conversation::getContactId)
                                .filter(id -> id != null && !id.isBlank())
                                .collect(Collectors.toSet());

                final Map<String, ContactResponse> contactMap = fetchContactMap(contactIds);

                return conversations.stream()
                                .map(conversation -> enrichConversationListResponse(conversation, contactMap))
                                .collect(Collectors.toList());
        }

        public ConversationPageResponse getConversationsByAgentIdPaged(String agentId, int page, int size) {
                Pageable pageable = PageRequest.of(page, size);
                return toConversationPage(conversationRepository
                                .findByAssignedAgentIdOrderByLastMessageSentAtDesc(agentId, pageable));
        }

        public ConversationPageResponse getAssignedConversationsByChannelView(String tenantId, String agentId,
                        InboxChannelView view, int page, int size) {
                Pageable pageable = PageRequest.of(page, size);
                return toConversationPage(conversationRepository
                                .findAssignedByChannelTypes(tenantId, agentId, view.getChannelTypes(), pageable));
        }

        public ConversationPageResponse getNeedsTeammateInputConversations(String tenantId, int page, int size) {
                return toConversationPage(
                                conversationRepository.findNeedsTeammateInput(tenantId, PageRequest.of(page, size)));
        }

        public ConversationPageResponse getEscalatedConversations(String tenantId, int page, int size) {
                return toConversationPage(conversationRepository.findEscalated(tenantId, PageRequest.of(page, size)));
        }

        public int countEscalated(String tenantId) {
                return tenantId == null ? 0 : conversationRepository.countEscalated(tenantId);
        }

        public int countAssignedByChannelView(String tenantId, String agentId, InboxChannelView view) {
                if (tenantId == null || agentId == null) {
                        return 0;
                }
                return conversationRepository.countAssignedByChannelTypes(tenantId, agentId, view.getChannelTypes());
        }

        public ConversationPageResponse scopedPage(
                        org.springframework.data.jpa.domain.Specification<Conversation> filter,
                        int page, int size) {
                return toConversationPage(conversationRepository.findAll(filter, PageRequest.of(page, size,
                                org.springframework.data.domain.Sort.by(
                                                org.springframework.data.domain.Sort.Order.desc("lastMessageSentAt")
                                                                .nullsLast(),
                                                org.springframework.data.domain.Sort.Order.desc("createdAt"),
                                                org.springframework.data.domain.Sort.Order.desc("id")))));
        }

        public long scopedCount(org.springframework.data.jpa.domain.Specification<Conversation> filter) {
                return conversationRepository.count(filter);
        }

        public ConversationPageResponse scopedRecent(String id,
                        iuh.fit.conversationservice.service.access.ConversationVisibility.Viewer viewer, int page,
                        int size) {
                var conversation = conversationRepository.findByIdAndTenantId(id, viewer.tenant())
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));
                return scopedPage(viewer.visible().and((c, q, cb) -> cb.and(
                                cb.equal(c.get("contactId"), conversation.getContactId()), cb.notEqual(c.get("id"), id),
                                cb.or(cb.isNull(c.get("isSpam")), cb.isFalse(c.get("isSpam"))))),
                                page, Math.min(size, MAX_RECENT_CONVERSATIONS_PAGE_SIZE));
        }

        public void addScopedSidebarMetadata(InboxSidebarSummaryResponse summary,
                        iuh.fit.conversationservice.service.access.ConversationVisibility.Viewer viewer) {
                var memberId = viewer.member().memberId();
                summary.addCount("mentions", Math.toIntExact(scopedUnreadMentions(viewer)));
                String scope = iuh.fit.conversationservice.service.access.ConversationVisibility.scope(viewer.member());
                if ("ALL_CONVERSATIONS".equals(scope)) {
                        summary.setTeamInboxes(teamInboxRepository
                                        .findActiveInboxesWithUnreadCountByTenantId(viewer.tenant()));
                } else if ("ASSIGNED_TO_THEIR_TEAMS_ONLY".equals(scope)) {
                        summary.setTeamInboxes(teamInboxRepository.findByMemberIdAndIsArchivedFalse(memberId));
                } else {
                        summary.setTeamInboxes(List.of());
                }
        }

        public long scopedUnreadMentions(
                        iuh.fit.conversationservice.service.access.ConversationVisibility.Viewer viewer) {
                return conversationMentionRepository
                                .count(viewer.mentions().and((m, q, cb) -> cb.isFalse(m.get("isRead"))));
        }

        private ConversationPageResponse toConversationPage(Page<Conversation> conversationPage) {

                Set<String> contactIds = conversationPage.getContent().stream()
                                .map(Conversation::getContactId)
                                .filter(id -> id != null && !id.isBlank())
                                .collect(Collectors.toSet());

                final Map<String, ContactResponse> contactMap = fetchContactMap(contactIds);

                List<ConversationListResponse> content = conversationPage.getContent().stream()
                                .map(conversation -> enrichConversationListResponse(conversation, contactMap))
                                .collect(Collectors.toList());

                return ConversationPageResponse.builder()
                                .conversations(content)
                                .hasMore(conversationPage.hasNext())
                                .page(conversationPage.getNumber())
                                .size(conversationPage.getSize())
                                .totalElements(conversationPage.getTotalElements())
                                .totalPages(conversationPage.getTotalPages())
                                .build();
        }

        private ConversationListResponse enrichConversationListResponse(Conversation conversation,
                        Map<String, ContactResponse> contactMap) {
                ConversationListResponse response = conversationMapper.toConversationListResponse(conversation);
                ContactResponse contact = contactMap.get(conversation.getContactId());

                if (contact != null) {
                        response.setContactName(resolveContactName(contact));
                        response.setContactAvatarUrl(contact.getAvatarUrl());
                } else {
                        response.setContactName(resolveFallbackContactName(conversation.getContactId()));
                }
                if (conversation.getInbox() != null) {
                        response.setInboxId(conversation.getInbox().getId());
                        response.setInboxName(conversation.getInbox().getName());
                }

                return response;
        }

        private ConversationDetailResponse enrichConversationDetailResponse(Conversation conversation,
                        Map<String, ContactResponse> contactMap) {
                ConversationDetailResponse response = conversationMapper.toConversationDetailResponse(conversation);
                ContactResponse contact = contactMap.get(conversation.getContactId());

                if (contact != null) {
                        response.setContactName(resolveContactName(contact));
                        response.setContactEmail(contact.getEmail());
                        response.setContactPhone(contact.getPhone());
                        response.setContactAvatarUrl(contact.getAvatarUrl());
                        response.setContactCompany(contact.getCompanyName());
                        response.setContactType(contact.getType());
                        response.setContactStatus(contact.getStatus());
                        response.setContactLastActivityAt(contact.getLastActivityAt());
                } else {
                        response.setContactName(resolveFallbackContactName(conversation.getContactId()));
                }

                if (conversation.getInbox() != null) {
                        response.setInboxId(conversation.getInbox().getId());
                        response.setInboxName(conversation.getInbox().getName());
                        response.setSelfAssignOnReply(conversation.getInbox().getSelfAssignOnReply());
                        response.setPresenceEnabled(conversation.getInbox().getPresenceEnabled() != null
                                        ? conversation.getInbox().getPresenceEnabled()
                                        : true);
                }
                enrichEmailChannelStatus(conversation, response);
                enrichChannelStatus(conversation, response);
                return response;
        }

        private void enrichEmailChannelStatus(Conversation conversation, ConversationDetailResponse response) {
                if (conversation.getChannelType() == null
                                || !"EMAIL".equalsIgnoreCase(conversation.getChannelType())) {
                        return;
                }

                String mailboxEmail = conversation.getEmailMailbox();
                if (mailboxEmail == null || mailboxEmail.isBlank()) {
                        response.setEmailChannelStatus("MISSING");
                        response.setEmailChannelCanSend(false);
                        response.setEmailChannelUnavailableReason("Conversation has no mailbox email");
                        return;
                }

                try {
                        EmailChannelStatusResponse status = channelClient
                                        .getEmailChannelStatus(
                                                        conversation.getTenantId(),
                                                        mailboxEmail,
                                                        conversation.getInbox() != null
                                                                        ? conversation.getInbox().getId()
                                                                        : null)
                                        .getBody();
                        if (status == null) {
                                response.setEmailChannelStatus("MISSING");
                                response.setEmailChannelCanSend(false);
                                response.setEmailChannelUnavailableReason("Email channel is missing");
                                return;
                        }

                        response.setEmailChannelId(status.getChannelId());
                        response.setBrandId(status.getBrandId());
                        response.setEmailChannelStatus(status.getStatus());
                        response.setEmailChannelCanSend(Boolean.TRUE.equals(status.getCanSend()));
                        response.setEmailChannelUnavailableReason(status.getReason());
                } catch (Exception ex) {
                        log.warn("Could not resolve email channel status for conversationId={} mailbox={}: {}",
                                        conversation.getId(), mailboxEmail, ex.getMessage());
                        response.setEmailChannelStatus("UNKNOWN");
                        response.setEmailChannelCanSend(false);
                        response.setEmailChannelUnavailableReason("Cannot verify email channel status");
                }
        }

        private void enrichChannelStatus(Conversation conversation, ConversationDetailResponse response) {
                if (conversation.getChannelType() == null
                                || "EMAIL".equalsIgnoreCase(conversation.getChannelType())) {
                        return;
                }

                if (conversation.getChannelId() == null || conversation.getChannelId().isBlank()) {
                        response.setChannelStatus("UNKNOWN");
                        response.setChannelCanSend(true);
                        return;
                }

                try {
                        ChannelStatusResponse status = channelClient.getChannelStatus(conversation.getChannelId())
                                        .getBody();
                        if (status == null) {
                                response.setChannelStatus("MISSING");
                                response.setChannelCanSend(false);
                                response.setChannelUnavailableReason("Channel is missing");
                                return;
                        }

                        response.setBrandId(status.getBrandId());
                        response.setChannelStatus(status.getStatus());
                        response.setChannelCanSend(Boolean.TRUE.equals(status.getCanSend()));
                        response.setChannelUnavailableReason(status.getReason());
                } catch (Exception ex) {
                        log.warn("Could not resolve channel status for conversationId={} channelId={}: {}",
                                        conversation.getId(), conversation.getChannelId(), ex.getMessage());
                        response.setChannelStatus("UNKNOWN");
                        response.setChannelCanSend(true);
                }
        }

        private String resolveContactName(ContactResponse contact) {
                if (contact.getName() != null && !contact.getName().isBlank()) {
                        String cleaned = cleanEmailDisplayName(contact.getName());
                        if (!cleaned.isBlank()) {
                                return cleaned;
                        }
                }

                if (contact.getEmail() != null && !contact.getEmail().isBlank()) {
                        return contact.getEmail();
                }

                if (contact.getPhone() != null && !contact.getPhone().isBlank()) {
                        return contact.getPhone();
                }

                return resolveFallbackContactName(contact.getId());
        }

        private String cleanEmailDisplayName(String rawName) {
                if (rawName == null) {
                        return "";
                }
                String cleaned = rawName;
                if (cleaned.contains("<")) {
                        cleaned = cleaned.substring(0, cleaned.indexOf('<')).trim();
                }
                return cleaned.replaceAll("^\"|\"$", "").trim();
        }

        private String resolveFallbackContactName(String contactId) {
                return "khach hang" + (contactId != null && !contactId.isBlank() ? " " + contactId : "");
        }

        @Transactional
        public int reassignContactId(String oldContactId, String newContactId) {
                return conversationRepository.reassignContactId(oldContactId, newContactId);
        }

        public Object getConversationsByInbox(String tenantId, String inboxId, Integer page, int size) {
                if (page != null) {
                        Pageable pageable = PageRequest.of(page, size);
                        Page<Conversation> conversationPage = (tenantId != null && !tenantId.isBlank())
                                        ? conversationRepository.findByTenantIdAndInboxIdPaged(tenantId, inboxId,
                                                        pageable)
                                        : conversationRepository.findByInboxIdPaged(inboxId, pageable);

                        Set<String> contactIds = conversationPage.getContent().stream()
                                        .map(Conversation::getContactId)
                                        .filter(id -> id != null && !id.isBlank())
                                        .collect(Collectors.toSet());

                        final Map<String, ContactResponse> contactMap = fetchContactMap(contactIds);

                        List<ConversationListResponse> content = conversationPage.getContent().stream()
                                        .map(conversation -> enrichConversationListResponse(conversation, contactMap))
                                        .collect(Collectors.toList());

                        return ConversationPageResponse.builder()
                                        .conversations(content)
                                        .page(conversationPage.getNumber())
                                        .size(conversationPage.getSize())
                                        .totalElements(conversationPage.getTotalElements())
                                        .totalPages(conversationPage.getTotalPages())
                                        .hasMore(!conversationPage.isLast())
                                        .build();
                }

                List<Conversation> conversations = (tenantId != null && !tenantId.isBlank())
                                ? conversationRepository.findByTenantIdAndInboxId(tenantId, inboxId)
                                : conversationRepository.findByInboxId(inboxId);

                Set<String> contactIds = conversations.stream()
                                .map(Conversation::getContactId)
                                .filter(id -> id != null && !id.isBlank())
                                .collect(Collectors.toSet());

                final Map<String, ContactResponse> contactMap = fetchContactMap(contactIds);

                return conversations.stream()
                                .map(conversation -> enrichConversationListResponse(conversation, contactMap))
                                .collect(Collectors.toList());
        }

        @Transactional
        public void markAsRead(String id) throws JsonProcessingException {
                Conversation conversation = conversationRepository.findById(id)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));

                conversation.setUnreadCount(0);
                Conversation saved = conversationRepository.save(conversation);

                Map<String, Object> data = new HashMap<>();
                data.put("eventName", "read_state.changed");
                data.putAll(buildConversationSummaryPayload(saved));
                data.put("unreadCount", 0);

                Map<String, Object> event = new HashMap<>();
                event.put("type", "conversation.updated");
                event.put("scope", "conversation");
                event.put("scopeId", saved.getId());
                event.put("workspaceId", saved.getTenantId());
                event.put("timestamp", Instant.now().toString());
                event.put("data", data);

                conversationOutboxRepository.save(
                                ConversationOutboxEvent.builder()
                                                .tenantId(saved.getTenantId())
                                                .aggregateType("conversation")
                                                .aggregateId(saved.getId())
                                                .workspaceId(saved.getTenantId())
                                                .eventType("conversation.updated")
                                                .exchange("redis")
                                                .routingKey("conversation:realtime-topic")
                                                .payload(objectMapper.writeValueAsString(event))
                                                .status(ConversationOutboxStatus.PENDING)
                                                .attempts(0)
                                                .maxAttempts(5)
                                                .createdAt(LocalDateTime.now())
                                                .nextRetryAt(LocalDateTime.now())
                                                .build());
        }

        @Transactional
        public void markAsUnRead(String id) throws JsonProcessingException {
                Conversation conversation = conversationRepository.findById(id)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));

                if (conversation.getUnreadCount() == null || conversation.getUnreadCount() <= 0) {
                        conversation.setUnreadCount(1);
                }

                Conversation saved = conversationRepository.save(conversation);

                Map<String, Object> data = new HashMap<>();
                data.put("eventName", "read_state.changed");
                data.putAll(buildConversationSummaryPayload(saved));
                data.put("unreadCount", saved.getUnreadCount());

                Map<String, Object> event = new HashMap<>();
                event.put("type", "conversation.updated");
                event.put("scope", "conversation");
                event.put("scopeId", saved.getId());
                event.put("workspaceId", saved.getTenantId());
                event.put("timestamp", Instant.now().toString());
                event.put("data", data);

                conversationOutboxRepository.save(
                                ConversationOutboxEvent.builder()
                                                .tenantId(saved.getTenantId())
                                                .aggregateType("conversation")
                                                .aggregateId(saved.getId())
                                                .workspaceId(saved.getTenantId())
                                                .eventType("conversation.updated")
                                                .exchange("redis")
                                                .routingKey("conversation:realtime-topic")
                                                .payload(objectMapper.writeValueAsString(event))
                                                .status(ConversationOutboxStatus.PENDING)
                                                .attempts(0)
                                                .maxAttempts(5)
                                                .createdAt(LocalDateTime.now())
                                                .nextRetryAt(LocalDateTime.now())
                                                .build());
        }

        @Transactional
        public String getOrCreateActiveConversation(String contactId, String channelType, String tenantId,
                        String channelId) {
                String effectiveChannelType = channelType != null && !channelType.isBlank()
                                ? channelType
                                : "WEB_WIDGET";

                // Phải tìm theo đúng kênh, không phải chỉ theo contact: cùng một người có
                // thể nhắn cho hai bot Telegram khác nhau của cùng tenant (contact được
                // khoá theo channelType + guestId nên là cùng một contact), hoặc có cả
                // kênh widget lẫn Telegram sau khi hai contact được merge. Tra theo mỗi
                // contactId thì tin nhắn rơi vào cuộc hội thoại của kênh khác và câu trả
                // lời của agent sẽ được gửi ra sai kênh.
                Optional<Conversation> latestOpt = Optional.empty();
                if (channelId != null && !channelId.isBlank()) {
                        latestOpt = conversationRepository
                                        .findFirstByContactIdAndChannelIdOrderByCreatedAtDesc(contactId, channelId);
                }
                if (latestOpt.isEmpty()) {
                        // Hội thoại tạo trước khi có cột channel_id: nhận theo loại kênh rồi
                        // điền channel_id ở dưới, để luồng đang chạy không bị cắt làm đôi.
                        latestOpt = conversationRepository
                                        .findFirstByContactIdAndChannelIdIsNullAndChannelTypeOrderByCreatedAtDesc(
                                                        contactId, effectiveChannelType);
                }

                if (latestOpt.isPresent()) {
                        Conversation existing = latestOpt.get();

                        // Nếu cuộc hội thoại đang hoạt động (chưa RESOLVED)
                        if (existing.getStatus() != ConversationStatus.RESOLVED) {
                                boolean needSave = false;

                                if ((existing.getTenantId() == null || existing.getTenantId().isBlank())
                                                && tenantId != null
                                                && !tenantId.isBlank()) {
                                        existing.setTenantId(tenantId);
                                        needSave = true;
                                }

                                // Conversation tạo trước khi có cột channel_id (hoặc do luồng khác tạo)
                                // vẫn cần biết kênh gốc để agent trả lời gửi ra đúng nơi.
                                if ((existing.getChannelId() == null || existing.getChannelId().isBlank())
                                                && channelId != null && !channelId.isBlank()) {
                                        existing.setChannelId(channelId);
                                        needSave = true;
                                }

                                if (existing.getInbox() == null && channelId != null && !channelId.isBlank()) {
                                        TeamInbox mappedInbox = teamInboxChannelMappingRepository
                                                        .findByChannelId(channelId)
                                                        .map(TeamInboxChannelMapping::getInbox)
                                                        .filter(inbox -> inbox != null && !inbox.isArchived())
                                                        .orElseGet(() -> teamInboxRepository
                                                                        .findByTenantIdAndIsDefaultTrue(tenantId)
                                                                        .filter(inbox -> !inbox.isArchived())
                                                                        .orElse(null));
                                        if (mappedInbox != null) {
                                                existing.setInbox(mappedInbox);
                                                needSave = true;
                                        }
                                }

                                if (existing.getUnreadCount() == null) {
                                        existing.setUnreadCount(0);
                                        needSave = true;
                                }

                                if (needSave) {
                                        conversationRepository.save(existing);
                                }
                                return existing.getId();
                        }

                        // Nếu cuộc hội thoại đã đóng (RESOLVED)
                        LocalDateTime now = LocalDateTime.now();
                        LocalDateTime closedAt = existing.getClosedAt() != null ? existing.getClosedAt()
                                        : existing.getUpdatedAt();

                        boolean awaitingCampaignReply = isAwaitingCampaignReply(existing);
                        if (closedAt != null && reopenDeadline(closedAt, awaitingCampaignReply).isAfter(now)) {
                                ConversationStatus fromStatus = existing.getStatus();
                                String previousAssignedAgentId = existing.getAssignedAgentId();
                                ConversationStatus toStatus;

                                if ((existing.getChannelId() == null || existing.getChannelId().isBlank())
                                                && channelId != null && !channelId.isBlank()) {
                                        existing.setChannelId(channelId);
                                }

                                // Xác định trạng thái mở lại
                                if (existing.getAssignedAgentId() != null && !existing.getAssignedAgentId().isBlank()) {
                                        if (isAgentOnline(existing.getAssignedAgentId())) {
                                                toStatus = ConversationStatus.AGENT_HANDLED;
                                        } else {
                                                // Agent phụ trách đang offline -> Xóa gán và đưa về trạng thái chờ tiếp
                                                // nhận chung
                                                existing.setAssignedAgentId(null);
                                                toStatus = ConversationStatus.PENDING_AGENT;
                                        }
                                } else {
                                        toStatus = awaitingCampaignReply ? ConversationStatus.PENDING_AGENT
                                                        : ConversationStatus.BOT_HANDLED;
                                }

                                existing.setStatus(toStatus);
                                existing.setHumanHandoffToken(null);
                                existing.setClosedAt(null);
                                existing.setUpdatedAt(now);
                                existing.setUnreadCount(1);

                                // Ghi nhận lịch sử chuyển trạng thái
                                ConversationStateTransition transition = ConversationStateTransition.builder()
                                                .conversation(existing)
                                                .fromStatus(fromStatus)
                                                .toStatus(toStatus)
                                                .assigneeId(existing.getAssignedAgentId())
                                                .trigger(StateTrigger.CUSTOMER_NEW_MESSAGE)
                                                .reason(awaitingCampaignReply
                                                                ? "Khách hàng trả lời tin chiến dịch, tự động mở lại cuộc hội thoại"
                                                                : "Khách hàng nhắn tin lại trong vòng 24h, tự động mở lại cuộc hội thoại")
                                                .timestamp(now)
                                                .build();
                                existing.getStateTransitions().add(transition);

                                Conversation saved = conversationRepository.save(existing);
                                transitionRecorder.trackCascaded(saved, transition, previousAssignedAgentId);

                                // Phát socket realtime thông báo đổi trạng thái cho Agent
                                publishStatusChangedEvent(saved);

                                return saved.getId();
                        }
                }

                // 2. Không tìm thấy cuộc hội thoại cũ hoặc cuộc hội thoại cũ đã đóng quá 24h ->
                // Tạo mới
                LocalDateTime now = LocalDateTime.now();

                TeamInbox targetInbox = null;
                if (channelId != null && !channelId.isBlank()) {
                        targetInbox = teamInboxChannelMappingRepository.findByChannelId(channelId)
                                        .map(TeamInboxChannelMapping::getInbox)
                                        .filter(inbox -> inbox != null && !inbox.isArchived())
                                        .orElseGet(() -> teamInboxRepository.findByTenantIdAndIsDefaultTrue(tenantId)
                                                        .filter(inbox -> !inbox.isArchived())
                                                        .orElse(null));
                } else if (tenantId != null && !tenantId.isBlank()) {
                        targetInbox = teamInboxRepository.findByTenantIdAndIsDefaultTrue(tenantId)
                                        .filter(inbox -> !inbox.isArchived())
                                        .orElse(null);
                }

                boolean finLive = isFinLiveForNewConversation(tenantId, effectiveChannelType, channelId);
                ConversationStatus initialStatus = finLive
                                ? ConversationStatus.BOT_HANDLED : ConversationStatus.PENDING_AGENT;
                Conversation newConv = Conversation.builder()
                                .tenantId(tenantId)
                                .contactId(contactId)
                                .channelType(effectiveChannelType)
                                .channelId(channelId)
                                .inbox(targetInbox)
                                .status(initialStatus)
                                .unreadCount(0)
                                .isSpam(false)
                                .createdAt(now)
                                .updatedAt(now)
                                .build();

                // Tạo state transition khởi tạo
                ConversationStateTransition transition = ConversationStateTransition.builder()
                                .conversation(newConv)
                                .fromStatus(null)
                                .toStatus(initialStatus)
                                .trigger(StateTrigger.CUSTOMER_NEW_MESSAGE)
                                .reason("Khởi tạo cuộc hội thoại mới")
                                .timestamp(now)
                                .build();
                newConv.getStateTransitions().add(transition);

                Conversation saved = conversationRepository.save(newConv);
                transitionRecorder.trackCascaded(saved, transition, null);
                if (!finLive) {
                        autoAssignIfPossible(saved);
                }
                return saved.getId();
        }

        private boolean isFinLiveForNewConversation(String tenantId, String channelType, String channelId) {
                if (tenantId == null || tenantId.isBlank()) {
                        return false;
                }
                try {
                        FinRoutingClient.InitialRouting routing =
                                        finRoutingClient.initialRouting(tenantId, channelType, channelId);
                        return routing != null && routing.finLive();
                } catch (FeignException e) {
                        log.warn("Fin routing unavailable; using human routing tenantId={} channelId={} status={}",
                                        tenantId, channelId, e.status());
                        return false;
                }
        }

        private static boolean isAwaitingCampaignReply(Conversation conversation) {
                return conversation.getOutboundCampaignId() != null
                                && !"CUSTOMER".equalsIgnoreCase(conversation.getLastMessageSenderType());
        }

        private LocalDateTime reopenDeadline(LocalDateTime closedAt, boolean awaitingCampaignReply) {
                return awaitingCampaignReply ? closedAt.plusDays(outboundReplyWindowDays)
                                : closedAt.plusHours(reopenThresholdHours);
        }

        public InboxSidebarSummaryResponse getSidebarSummary(String memberId, String tenantId) {
                InboxSidebarSummaryResponse summary = new InboxSidebarSummaryResponse();
                summary.addCount("assignedToMe", conversationRepository.countAssignedToMe(memberId));
                summary.addCount("unassigned",
                                tenantId != null ? conversationRepository.countUnassignedByTenantId(tenantId) : 0);
                summary.addCount("allConversations", conversationRepository.countAllActive(tenantId));
                summary.addCount("needsInput",
                                tenantId != null ? conversationRepository.countNeedsTeammateInput(tenantId) : 0);
                // slaWarning do ConversationController bổ sung
                // (SlaSummaryService.countWarning).
                summary.addCount("mentions", conversationMentionRepository
                                .countByTenantIdAndMentionedAgentIdAndIsReadFalse(tenantId, memberId));

                summary.setTeamInboxes(teamInboxRepository.findByMemberIdAndIsArchivedFalse(memberId));
                return summary;
        }

        @Transactional
        public String createOrRouteConversation(String tenantId, String channelId, String customerContactId,
                        String channelType) {
                System.out.println("tenantId=" + tenantId + " channelId=" + channelId + " customerContactId="
                                + customerContactId + " channelType=" + channelType);

                String finalChannelType = (channelType != null && !channelType.isBlank()) ? channelType : "WEB_WIDGET";

                // Cùng lý do như getOrCreateActiveConversation: chỉ tái dùng cuộc hội thoại
                // thuộc đúng kênh, nếu không tin nhắn của kênh này sẽ rơi vào kênh khác.
                List<Conversation> activeList = conversationRepository
                                .findActiveConversationsByContactId(customerContactId);
                Optional<Conversation> sameChannel = activeList.stream()
                                .filter(c -> channelId != null && channelId.equals(c.getChannelId()))
                                .findFirst();
                if (sameChannel.isEmpty()) {
                        // Dữ liệu cũ chưa có channel_id -> khớp tạm theo loại kênh.
                        sameChannel = activeList.stream()
                                        .filter(c -> c.getChannelId() == null
                                                        && finalChannelType.equals(c.getChannelType()))
                                        .findFirst();
                }
                if (sameChannel.isPresent()) {
                        return sameChannel.get().getId();
                }

                TeamInbox targetInbox = teamInboxChannelMappingRepository.findByChannelId(channelId)
                                .map(mapping -> mapping.getInbox())
                                .orElseGet(() -> {
                                        log.warn("⚠️ No mapping found for channelId={}. Routing to General/Default Inbox for tenantId={}",
                                                        channelId, tenantId);
                                        return teamInboxRepository.findByTenantIdAndIsDefaultTrue(tenantId)
                                                        .orElse(null);
                                });

                Conversation conversation = Conversation.builder()
                                .tenantId(tenantId)
                                .contactId(customerContactId)
                                .channelType(finalChannelType)
                                .channelId(channelId)
                                .status(ConversationStatus.PENDING_AGENT)
                                .inbox(targetInbox)
                                .createdAt(LocalDateTime.now())
                                .updatedAt(LocalDateTime.now())
                                .build();
                Conversation savedConversation = conversationRepository.save(conversation);
                transitionRecorder.record(savedConversation, null, null, StateTrigger.CUSTOMER_NEW_MESSAGE, null);
                log.info("🎯 Successfully routed Conversation id={} to Inbox={}",
                                savedConversation.getId(),
                                targetInbox != null ? targetInbox.getName() : "Unassigned");
                return savedConversation.getId();
        }

        @Transactional(readOnly = true)
        public List<ConversationListResponse> getUnassignedConversations(String tenantId) {
                List<Conversation> conversations = conversationRepository
                                .findUnassignedConversationsByTenantId(tenantId);
                Set<String> contactIds = conversations.stream()
                                .map(Conversation::getContactId)
                                .filter(id -> id != null && !id.isBlank())
                                .collect(Collectors.toSet());

                final Map<String, ContactResponse> contactMap = fetchContactMap(contactIds);

                return conversations.stream()
                                .map(conversation -> enrichConversationListResponse(conversation, contactMap))
                                .collect(Collectors.toList());
        }

        @Transactional(readOnly = true)
        public ConversationPageResponse getUnassignedConversationsPaged(String tenantId, String memberId, int page,
                        int size) {
                Pageable pageable = PageRequest.of(page, size);
                Page<Conversation> conversationPage;
                if (memberId != null && !memberId.isBlank()) {
                        conversationPage = conversationRepository.findUnassignedConversationsByTenantIdAndMemberId(
                                        tenantId,
                                        memberId, pageable);
                } else {
                        // Nếu không có memberId (Admin/Owner xem toàn bộ Workspace)
                        conversationPage = conversationRepository.findUnassignedConversationsByTenantId(tenantId,
                                        pageable);
                }

                Set<String> contactIds = conversationPage.getContent().stream()
                                .map(Conversation::getContactId)
                                .filter(id -> id != null && !id.isBlank())
                                .collect(Collectors.toSet());

                final Map<String, ContactResponse> contactMap = fetchContactMap(contactIds);

                List<ConversationListResponse> content = conversationPage.getContent().stream()
                                .map(conversation -> enrichConversationListResponse(conversation, contactMap))
                                .collect(Collectors.toList());

                return ConversationPageResponse.builder()
                                .conversations(content)
                                .hasMore(conversationPage.hasNext())
                                .page(conversationPage.getNumber())
                                .size(conversationPage.getSize())
                                .totalElements(conversationPage.getTotalElements())
                                .totalPages(conversationPage.getTotalPages())
                                .build();
        }

        @Transactional(readOnly = true)
        public ConversationPageResponse getRecentConversations(String conversationId, String tenantId, int page,
                        int size) {
                Conversation conversation = conversationRepository.findByIdAndTenantId(conversationId, tenantId)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));

                String contactId = conversation.getContactId();
                int pageSize = Math.min(size, MAX_RECENT_CONVERSATIONS_PAGE_SIZE);
                if (contactId == null || contactId.isBlank()) {
                        return ConversationPageResponse.builder()
                                        .conversations(List.of())
                                        .page(page)
                                        .size(pageSize)
                                        .build();
                }

                Page<Conversation> conversationPage = conversationRepository.findRecentByContact(tenantId, contactId,
                                conversationId, PageRequest.of(page, pageSize));
                final Map<String, ContactResponse> contactMap = fetchContactMap(Set.of(contactId));

                List<ConversationListResponse> content = conversationPage.getContent().stream()
                                .map(recent -> enrichConversationListResponse(recent, contactMap))
                                .collect(Collectors.toList());

                return ConversationPageResponse.builder()
                                .conversations(content)
                                .hasMore(conversationPage.hasNext())
                                .page(conversationPage.getNumber())
                                .size(conversationPage.getSize())
                                .totalElements(conversationPage.getTotalElements())
                                .totalPages(conversationPage.getTotalPages())
                                .build();
        }

        public ConversationPageResponse getConvesationResolved(String tenantId, int page, int size) {
                Pageable pageable = PageRequest.of(page, size);
                Page<Conversation> conversationPage = conversationRepository.findByTenantIdAndStatus_Resolved(tenantId,
                                pageable);

                Set<String> contactIds = conversationPage.getContent().stream()
                                .map(Conversation::getContactId)
                                .filter(id -> id != null && !id.isBlank())
                                .collect(Collectors.toSet());

                final Map<String, ContactResponse> contactMap = fetchContactMap(contactIds);

                List<ConversationListResponse> content = conversationPage.getContent().stream()
                                .map(conversation -> enrichConversationListResponse(conversation, contactMap))
                                .collect(Collectors.toList());

                return ConversationPageResponse.builder()
                                .conversations(content)
                                .hasMore(conversationPage.hasNext())
                                .page(conversationPage.getNumber())
                                .size(conversationPage.getSize())
                                .totalElements(conversationPage.getTotalElements())
                                .totalPages(conversationPage.getTotalPages())
                                .build();
        }

        @Transactional(readOnly = true)
        public ConversationPageResponse getConvesationIsSpam(String tenantId, int page, int size) {
                Pageable pageable = PageRequest.of(page, size);
                Page<Conversation> conversationPage = conversationRepository.findByTenantIdAndisSpam(tenantId,
                                pageable);

                Set<String> contactIds = conversationPage.getContent().stream()
                                .map(Conversation::getContactId)
                                .filter(id -> id != null && !id.isBlank())
                                .collect(Collectors.toSet());

                final Map<String, ContactResponse> contactMap = fetchContactMap(contactIds);

                List<ConversationListResponse> content = conversationPage.getContent().stream()
                                .map(conversation -> enrichConversationListResponse(conversation, contactMap))
                                .collect(Collectors.toList());

                return ConversationPageResponse.builder()
                                .conversations(content)
                                .hasMore(conversationPage.hasNext())
                                .page(conversationPage.getNumber())
                                .size(conversationPage.getSize())
                                .totalElements(conversationPage.getTotalElements())
                                .totalPages(conversationPage.getTotalPages())
                                .build();
        }

        @Transactional(readOnly = true)
        public ConversationPageResponse getAllConvesationActive(String tenantId, int page, int size) {
                Pageable pageable = PageRequest.of(page, size);
                Page<Conversation> conversationPage = conversationRepository.getAllConversationActive(tenantId,
                                pageable);

                Set<String> contactIds = conversationPage.getContent().stream()
                                .map(Conversation::getContactId)
                                .filter(id -> id != null && !id.isBlank())
                                .collect(Collectors.toSet());

                final Map<String, ContactResponse> contactMap = fetchContactMap(contactIds);

                List<ConversationListResponse> content = conversationPage.getContent().stream()
                                .map(conversation -> enrichConversationListResponse(conversation, contactMap))
                                .collect(Collectors.toList());

                return ConversationPageResponse.builder()
                                .conversations(content)
                                .hasMore(conversationPage.hasNext())
                                .page(conversationPage.getNumber())
                                .size(conversationPage.getSize())
                                .totalElements(conversationPage.getTotalElements())
                                .totalPages(conversationPage.getTotalPages())
                                .build();
        }

        /**
         * Dựng trang hội thoại từ danh sách id đã sắp sẵn (ví dụ view SLA Warning sắp
         * theo hạn SLA),
         * giữ nguyên thứ tự của danh sách id.
         */
        @Transactional(readOnly = true)
        public ConversationPageResponse buildConversationPage(org.springframework.data.domain.Page<String> idPage) {
                List<String> orderedIds = idPage.getContent();
                Map<String, Conversation> byId = conversationRepository.findAllById(orderedIds).stream()
                                .collect(Collectors.toMap(Conversation::getId, c -> c));
                List<Conversation> ordered = orderedIds.stream().map(byId::get).filter(Objects::nonNull).toList();

                Set<String> contactIds = ordered.stream()
                                .map(Conversation::getContactId)
                                .filter(id -> id != null && !id.isBlank())
                                .collect(Collectors.toSet());
                final Map<String, ContactResponse> contactMap = fetchContactMap(contactIds);

                return ConversationPageResponse.builder()
                                .conversations(ordered.stream()
                                                .map(conversation -> enrichConversationListResponse(conversation,
                                                                contactMap))
                                                .collect(Collectors.toList()))
                                .hasMore(idPage.hasNext())
                                .page(idPage.getNumber())
                                .size(idPage.getSize())
                                .totalElements(idPage.getTotalElements())
                                .totalPages(idPage.getTotalPages())
                                .build();
        }

        @Transactional
        public ConversationDetailResponse assignAgent(String tenantId, String userId, String conversationId,
                        String agentId, Integer version) {
                Conversation conversation = conversationRepository
                                .findByIdAndTenantIdForUpdate(conversationId, tenantId)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));

                boolean assigning = agentId != null && !agentId.isBlank();
                if (assigning && conversation.getInbox() != null
                                && !inboxAccessService.isInboxMember(conversation.getInbox().getId(), agentId)) {
                        InboxAccessService.Requester requester = inboxAccessService.resolve(tenantId, userId);
                        if (!(requester.admin() && agentId.equals(requester.memberId()))) {
                                throw new AppException(ErrorCode.AGENT_NOT_IN_INBOX);
                        }
                }

                String previousAssignedAgentId = conversation.getAssignedAgentId();
                ConversationStatus previousStatus = conversation.getStatus();
                LocalDateTime dbNow = LocalDateTime.now();

                conversation.setAssignedAgentId(assigning ? agentId : null);
                conversation.setUpdatedAt(dbNow);

                if (assigning) {
                        if (conversation.getStatus() == ConversationStatus.PENDING_AGENT
                                        || conversation.getStatus() == ConversationStatus.BOT_HANDLED) {
                                conversation.setStatus(ConversationStatus.AGENT_HANDLED);
                        }
                } else if (conversation.getStatus() != ConversationStatus.RESOLVED) {
                        conversation.setStatus(ConversationStatus.PENDING_AGENT);
                }

                Conversation saved = conversationRepository.save(conversation);
                transitionRecorder.record(saved, previousStatus, previousAssignedAgentId,
                                assigning ? StateTrigger.AGENT_TAKE_OVER : StateTrigger.AGENT_RETURN_TO_QUEUE,
                                "manual_assign");

                publishAssigneeChanged(saved, previousAssignedAgentId);
                return statusResponse(saved);
        }

        private void publishAssigneeChanged(Conversation saved, String previousAssignedAgentId) {
                Map<String, Object> eventPayload = new HashMap<>();
                eventPayload.put("eventName", "assignee.changed");
                eventPayload.putAll(buildConversationSummaryPayload(saved));
                eventPayload.put("previousAssignedAgentId", previousAssignedAgentId);
                eventPayload.put("assignedAgentId", saved.getAssignedAgentId());
                eventPayload.put("status", saved.getStatus() != null ? saved.getStatus().name() : null);

                Map<String, Object> realtimeEvent = new HashMap<>();
                realtimeEvent.put("type", "conversation.updated");
                realtimeEvent.put("scope", "conversation");
                realtimeEvent.put("scopeId", saved.getId());
                realtimeEvent.put("workspaceId", saved.getTenantId());
                realtimeEvent.put("timestamp", Instant.now().toString());
                realtimeEvent.put("data", eventPayload);

                try {
                        String payloadJson = objectMapper.writeValueAsString(realtimeEvent);

                        ConversationOutboxEvent outboxEvent = ConversationOutboxEvent.builder()
                                        .tenantId(saved.getTenantId())
                                        .aggregateType("conversation")
                                        .aggregateId(saved.getId())
                                        .workspaceId(saved.getTenantId())
                                        .eventType("conversation.updated")
                                        .exchange("redis")
                                        .routingKey(CONVERSATION_REALTIME_TOPIC)
                                        .payload(payloadJson)
                                        .status(ConversationOutboxStatus.PENDING)
                                        .attempts(0)
                                        .maxAttempts(5)
                                        .createdAt(saved.getUpdatedAt())
                                        .nextRetryAt(saved.getUpdatedAt())
                                        .build();

                        conversationOutboxRepository.save(outboxEvent);
                } catch (Exception e) {
                        throw new RuntimeException("Failed to create outbox event for conversationId=" + saved.getId(),
                                        e);
                }
        }

        @Transactional
        public ConversationDetailResponse markAsResolved(String id) throws JsonProcessingException {
                Conversation conversation = conversationRepository.findById(id)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));

                conversation.setStatus(ConversationStatus.RESOLVED);
                conversation.setHumanHandoffToken(null);
                conversation.setUpdatedAt(LocalDateTime.now());
                conversation.setClosedAt(LocalDateTime.now());

                Conversation saved = conversationRepository.save(conversation);

                Map<String, Object> data = new HashMap<>();
                data.put("eventName", "status.changed");
                data.putAll(buildConversationSummaryPayload(saved));
                data.put("status", saved.getStatus().name());

                Map<String, Object> event = new HashMap<>();
                event.put("type", "conversation.updated");
                event.put("scope", "conversation");
                event.put("scopeId", saved.getId());
                event.put("workspaceId", saved.getTenantId());
                event.put("timestamp", Instant.now().toString());
                event.put("data", data);

                conversationOutboxRepository.save(
                                ConversationOutboxEvent.builder()
                                                .tenantId(saved.getTenantId())
                                                .aggregateType("conversation")
                                                .aggregateId(saved.getId())
                                                .workspaceId(saved.getTenantId())
                                                .eventType("conversation.updated")
                                                .exchange("redis")
                                                .routingKey("conversation:realtime-topic")
                                                .payload(objectMapper.writeValueAsString(event))
                                                .status(ConversationOutboxStatus.PENDING)
                                                .attempts(0)
                                                .maxAttempts(5)
                                                .createdAt(LocalDateTime.now())
                                                .nextRetryAt(LocalDateTime.now())
                                                .build());

                return enrichConversationDetailResponse(saved, fetchContactMap(
                                saved.getContactId() == null ? Set.of() : Set.of(saved.getContactId())));
        }

        @Transactional
        public ConversationDetailResponse markAsSpam(String id) throws JsonProcessingException {
                Conversation conversation = conversationRepository.findById(id)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));

                conversation.setIsSpam(true);
                conversation.setUpdatedAt(LocalDateTime.now());

                Conversation saved = conversationRepository.save(conversation);

                Map<String, Object> data = new HashMap<>();
                data.put("eventName", "status.changed");
                data.putAll(buildConversationSummaryPayload(saved));
                data.put("status", "SPAM");

                Map<String, Object> event = new HashMap<>();
                event.put("type", "conversation.updated");
                event.put("scope", "conversation");
                event.put("scopeId", saved.getId());
                event.put("workspaceId", saved.getTenantId());
                event.put("timestamp", Instant.now().toString());
                event.put("data", data);

                conversationOutboxRepository.save(
                                ConversationOutboxEvent.builder()
                                                .tenantId(saved.getTenantId())
                                                .aggregateType("conversation")
                                                .aggregateId(saved.getId())
                                                .workspaceId(saved.getTenantId())
                                                .eventType("conversation.updated")
                                                .exchange("redis")
                                                .routingKey("conversation:realtime-topic")
                                                .payload(objectMapper.writeValueAsString(event))
                                                .status(ConversationOutboxStatus.PENDING)
                                                .attempts(0)
                                                .maxAttempts(5)
                                                .createdAt(LocalDateTime.now())
                                                .nextRetryAt(LocalDateTime.now())
                                                .build());

                return enrichConversationDetailResponse(saved, fetchContactMap(
                                saved.getContactId() == null ? Set.of() : Set.of(saved.getContactId())));
        }

        @Transactional
        public ConversationDetailResponse changeConversationInbox(String tenantId, String conversationId,
                        String inboxId) {
                if (inboxId == null || inboxId.isBlank()) {
                        throw new AppException(ErrorCode.INVALID_REQUEST);
                }

                Conversation conversation = conversationRepository.findByIdAndTenantId(conversationId, tenantId)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));

                String previousInboxId = conversation.getInbox() != null ? conversation.getInbox().getId() : null;
                if (inboxId.equals(previousInboxId)) {
                        return enrichConversationDetailResponse(
                                        conversation,
                                        fetchContactMap(conversation.getContactId() == null ? Set.of()
                                                        : Set.of(conversation.getContactId())));
                }

                TeamInbox newInbox = teamInboxRepository.findById(inboxId)
                                .orElseThrow(() -> new AppException(ErrorCode.INVALID_REQUEST));

                if (newInbox.isArchived()) {
                        throw new AppException(ErrorCode.INVALID_REQUEST);
                }

                if (conversation.getTenantId() != null && newInbox.getTenantId() != null
                                && !conversation.getTenantId().equals(newInbox.getTenantId())) {
                        throw new AppException(ErrorCode.INVALID_REQUEST);
                }

                String previousAssignedAgentId = conversation.getAssignedAgentId();
                ConversationStatus previousStatus = conversation.getStatus();
                LocalDateTime now = LocalDateTime.now();

                conversation.setInbox(newInbox);
                conversation.setLastHandoffAt(now);
                conversation.setUpdatedAt(now);

                boolean assigneeStillValid = previousAssignedAgentId != null
                                && !previousAssignedAgentId.isBlank()
                                && teamInboxMemberRepository
                                                .findByInboxIdAndMemberId(newInbox.getId(), previousAssignedAgentId)
                                                .isPresent();

                if (!assigneeStillValid) {
                        conversation.setAssignedAgentId(null);
                        if (conversation.getStatus() != ConversationStatus.RESOLVED) {
                                conversation.setStatus(ConversationStatus.PENDING_AGENT);
                        }
                } else if (conversation.getStatus() == ConversationStatus.PENDING_AGENT
                                || conversation.getStatus() == ConversationStatus.BOT_HANDLED) {
                        conversation.setStatus(ConversationStatus.AGENT_HANDLED);
                }

                Conversation saved = conversationRepository.save(conversation);
                transitionRecorder.record(saved, previousStatus, previousAssignedAgentId,
                                assigneeStillValid ? StateTrigger.AGENT_TAKE_OVER : StateTrigger.AGENT_RETURN_TO_QUEUE,
                                "inbox_changed");

                Map<String, Object> eventPayload = new HashMap<>();
                eventPayload.put("eventName", "conversation.inbox_changed");
                eventPayload.putAll(buildConversationSummaryPayload(saved));
                eventPayload.put("previousInboxId", previousInboxId);
                eventPayload.put("previousAssignedAgentId", previousAssignedAgentId);
                eventPayload.put("assignedAgentId", saved.getAssignedAgentId());
                eventPayload.put("status", saved.getStatus() != null ? saved.getStatus().name() : null);

                Map<String, Object> realtimeEvent = new HashMap<>();
                realtimeEvent.put("type", "conversation.updated");
                realtimeEvent.put("scope", "conversation");
                realtimeEvent.put("scopeId", saved.getId());
                realtimeEvent.put("workspaceId", saved.getTenantId());
                realtimeEvent.put("timestamp", Instant.now().toString());
                realtimeEvent.put("data", eventPayload);

                try {
                        ConversationOutboxEvent outboxEvent = ConversationOutboxEvent.builder()
                                        .tenantId(saved.getTenantId())
                                        .aggregateType("conversation")
                                        .aggregateId(saved.getId())
                                        .workspaceId(saved.getTenantId())
                                        .eventType("conversation.updated")
                                        .exchange("redis")
                                        .routingKey(CONVERSATION_REALTIME_TOPIC)
                                        .payload(objectMapper.writeValueAsString(realtimeEvent))
                                        .status(ConversationOutboxStatus.PENDING)
                                        .attempts(0)
                                        .maxAttempts(5)
                                        .createdAt(now)
                                        .nextRetryAt(now)
                                        .build();

                        conversationOutboxRepository.save(outboxEvent);
                } catch (Exception e) {
                        throw new RuntimeException("Failed to create inbox change outbox event for conversationId="
                                        + conversationId, e);
                }

                return enrichConversationDetailResponse(
                                saved,
                                fetchContactMap(saved.getContactId() == null ? Set.of()
                                                : Set.of(saved.getContactId())));
        }

        private Map<String, Object> buildConversationSummaryPayload(Conversation conversation) {
                Map<String, Object> payload = new HashMap<>();
                payload.put("conversationId", conversation.getId());
                payload.put("contactId", conversation.getContactId());
                payload.put("channelType", conversation.getChannelType());
                payload.put("status", conversation.getStatus() != null ? conversation.getStatus().name() : null);
                payload.put("assignedAgentId", conversation.getAssignedAgentId());
                payload.put("createdAt", conversation.getCreatedAt());
                payload.put("updatedAt", conversation.getUpdatedAt());
                payload.put("closedAt", conversation.getClosedAt());
                payload.put("isSpam", conversation.getIsSpam());
                payload.put("lastReadMessageId", conversation.getLastReadMessageId());
                payload.put("lastHandoffAt", conversation.getLastHandoffAt());
                payload.put("lastMessageContent", conversation.getLastMessageContent());
                payload.put("lastMessageSentAt", conversation.getLastMessageSentAt());
                payload.put("lastMessageSenderType", conversation.getLastMessageSenderType());
                payload.put("unreadCount", conversation.getUnreadCount());
                payload.put("inboxId", conversation.getInbox() != null ? conversation.getInbox().getId() : null);
                payload.put("inboxName", conversation.getInbox() != null ? conversation.getInbox().getName() : null);
                return payload;
        }

        private void autoAssignIfPossible(Conversation conversation) {
                TeamInbox inbox = conversation.getInbox();
                if (inbox == null || inbox.isArchived()) {
                        log.debug("No active inbox assigned, skipping auto-assignment for conversation={}",
                                        conversation.getId());
                        return;
                }

                AssignmentMethod method = inbox.getAssignmentMethod();
                if (method == null || method == AssignmentMethod.MANUAL) {
                        log.debug("Inbox {} uses MANUAL assignment, skipping", inbox.getId());
                        return;
                }
                if (!planEntitlementGuard.hasAssignmentMethodFeature(conversation.getTenantId(), method)) {
                        log.info("Auto-assignment method={} not entitled for tenant={}, falling back to MANUAL for conversation={}",
                                        method, conversation.getTenantId(), conversation.getId());
                        return;
                }

                try {
                        var strategy = assignmentStrategyFactory.getStrategy(method);
                        Optional<String> agentId = strategy.selectAgent(inbox, conversation);

                        if (agentId.isPresent()) {
                                ConversationStatus previousStatus = conversation.getStatus();
                                String previousAssignedAgentId = conversation.getAssignedAgentId();
                                conversation.setAssignedAgentId(agentId.get());
                                conversation.setStatus(ConversationStatus.AGENT_HANDLED);
                                Conversation saved = conversationRepository.save(conversation);
                                transitionRecorder.record(saved, previousStatus, previousAssignedAgentId,
                                                StateTrigger.AGENT_TAKE_OVER, "auto_assign");
                                log.info("Auto-assigned conversation {} to agent {} via {}",
                                                conversation.getId(), agentId.get(), method);
                        } else {
                                log.info(" No available agent for conversation {} via {}, staying PENDING_AGENT",
                                                conversation.getId(), method);
                        }
                } catch (Exception e) {
                        log.error("Failed to auto-assign conversation {}: {}", conversation.getId(), e.getMessage());
                }
        }

        // public Page<MentionResponse> getMentions(String tenantId, String agentId, int
        // page, int size) {
        // Pageable pageable = PageRequest.of(page, size);
        // Page<ConversationMention> mentionPage = conversationMentionRepository
        // .findByTenantIdAndMentionedAgentIdOrderByCreatedAtDesc(tenantId, agentId,
        // pageable);
        // List<MentionResponse> dtos = mentionPage.getContent().stream()
        // .map(MentionResponse::from)
        // .collect(Collectors.toList());
        // return new PageImpl<>(dtos, pageable, mentionPage.getTotalElements());
        // }

        @Transactional
        public void markMentionAsRead(String mentionId) {
                ConversationMention mention = conversationMentionRepository.findById(mentionId)
                                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));
                mention.setIsRead(true);
                mention.setReadAt(LocalDateTime.now());
                conversationMentionRepository.save(mention);
        }

        public long countUnreadMentions(String tenantId, String agentId) {
                return conversationMentionRepository.countByTenantIdAndMentionedAgentIdAndIsReadFalse(tenantId,
                                agentId);
        }

        @Transactional
        public void markConversationMentionsAsRead(String conversationId, String mentionedAgentId) {
                conversationMentionRepository.markConversationMentionsAsRead(conversationId, mentionedAgentId,
                                LocalDateTime.now());
        }

        @Transactional(readOnly = true)
        public Page<MentionResponse> getMentions(
                        iuh.fit.conversationservice.service.access.ConversationVisibility.Viewer viewer, int page,
                        int size) {
                String agentId = viewer.member().memberId();
                Pageable pageable = PageRequest.of(page, size,
                                org.springframework.data.domain.Sort.by(
                                                org.springframework.data.domain.Sort.Direction.DESC, "createdAt",
                                                "id"));
                Page<ConversationMention> mentionPage = conversationMentionRepository.findAll(viewer.mentions(),
                                pageable);

                Set<String> contactIds = mentionPage.getContent().stream()
                                .map(m -> m.getConversation() != null ? m.getConversation().getContactId() : null)
                                .filter(id -> id != null && !id.isBlank())
                                .collect(Collectors.toSet());

                final Map<String, ContactResponse> contactMap = fetchContactMap(contactIds);

                List<MentionResponse> dtos = mentionPage.getContent().stream()
                                .map(m -> {
                                        int count = conversationMentionRepository
                                                        .countByConversationIdAndMentionedAgentIdAndIsReadFalse(
                                                                        m.getConversation().getId(), agentId);
                                        MentionResponse res = MentionResponse.from(m);
                                        res.setUnreadMentionCount(count);
                                        if (res.getConversation() != null) {
                                                ContactResponse contact = contactMap
                                                                .get(m.getConversation().getContactId());
                                                if (contact != null) {
                                                        res.getConversation().setContactName(contact.getName());
                                                        res.getConversation().setContactAvatar(contact.getAvatarUrl());
                                                }
                                        }
                                        return res;
                                })
                                .collect(Collectors.toList());
                return new PageImpl<>(dtos, pageable, mentionPage.getTotalElements());
        }

        private boolean isAgentOnline(String agentId) {
                if (agentId == null || agentId.isBlank())
                        return false;
                String status = redisTemplate.opsForValue().get("presence:user:" + agentId + ":status");
                return "ONLINE".equalsIgnoreCase(status);
        }

        private void publishStatusChangedEvent(Conversation conversation) {
                Map<String, Object> eventPayload = new HashMap<>();
                eventPayload.put("eventName", "status.changed");
                eventPayload.putAll(buildConversationSummaryPayload(conversation));

                Map<String, Object> realtimeEvent = new HashMap<>();
                realtimeEvent.put("type", "conversation.updated");
                realtimeEvent.put("scope", "conversation");
                realtimeEvent.put("scopeId", conversation.getId());
                realtimeEvent.put("workspaceId", conversation.getTenantId());
                realtimeEvent.put("timestamp", Instant.now().toString());
                realtimeEvent.put("data", eventPayload);

                try {
                        String payloadJson = objectMapper.writeValueAsString(realtimeEvent);
                        ConversationOutboxEvent outboxEvent = ConversationOutboxEvent.builder()
                                        .tenantId(conversation.getTenantId())
                                        .workspaceId(conversation.getTenantId())
                                        .aggregateType("conversation")
                                        .aggregateId(conversation.getId())
                                        .eventType("conversation.updated")
                                        .exchange("redis")
                                        .routingKey(CONVERSATION_REALTIME_TOPIC)
                                        .payload(payloadJson)
                                        .createdAt(LocalDateTime.now())
                                        .nextRetryAt(LocalDateTime.now())
                                        .build();
                        conversationOutboxRepository.save(outboxEvent);
                } catch (Exception e) {
                        log.error("Failed to build status changed outbox event for conversationId={}",
                                        conversation.getId(), e);
                }
        }

        @Transactional(readOnly = true)
        public ConversationPageResponse getSecureUnassignedConversationsPaged(String tenantId, String userId, int page,
                        int size) {
                Pageable pageable = PageRequest.of(page, size);
                Page<Conversation> conversationPage;

                String memberId = null;
                String role = "MEMBER";

                try {
                        Map<String, Object> memberDetail = membershipClient.getMemberDetail(tenantId, userId);
                        if (memberDetail != null) {
                                memberId = (String) memberDetail.get("id");
                                role = (String) memberDetail.get("role");
                        }
                } catch (Exception e) {
                        log.error("Failed to fetch member details from membership-service for tenantId={}, userId={}",
                                        tenantId, userId, e);
                }

                if ("OWNER".equalsIgnoreCase(role) || "ADMIN".equalsIgnoreCase(role)) {
                        conversationPage = conversationRepository.findUnassignedConversationsByTenantId(tenantId,
                                        pageable);
                } else if (memberId != null && !memberId.isBlank()) {
                        conversationPage = conversationRepository
                                        .findUnassignedConversationsByTenantIdAndMemberId(tenantId, memberId, pageable);
                } else {
                        return ConversationPageResponse.builder()
                                        .conversations(new ArrayList<>())
                                        .hasMore(false)
                                        .page(page)
                                        .build();
                }

                Set<String> contactIds = conversationPage.getContent().stream()
                                .map(Conversation::getContactId)
                                .filter(id -> id != null && !id.isBlank())
                                .collect(Collectors.toSet());

                final Map<String, ContactResponse> contactMap = fetchContactMap(contactIds);

                List<ConversationListResponse> content = conversationPage.getContent().stream()
                                .map(conversation -> enrichConversationListResponse(conversation, contactMap))
                                .collect(Collectors.toList());

                return ConversationPageResponse.builder()
                                .conversations(content)
                                .hasMore(conversationPage.hasNext())
                                .page(conversationPage.getNumber())
                                .build();
        }

}
