package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.dto.response.*;
import iuh.fit.conversationservice.dto.request.ConversationRequest;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.mapper.ConversationMapper;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.repository.TeamInboxChannelMappingRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class ConversationService {
    private final ConversationRepository conversationRepository;
    private final ConversationMapper conversationMapper;
    private final ContactServiceClient contactServiceClient;
    private final TeamInboxRepository teamInboxRepository;
    private final TeamInboxChannelMappingRepository teamInboxChannelMappingRepository;

    public ConversationService(
            ConversationRepository conversationRepository,
            ConversationMapper conversationMapper,
            ContactServiceClient contactServiceClient, TeamInboxRepository teamInboxRepository,
            TeamInboxChannelMappingRepository teamInboxChannelMappingRepository) {
        this.conversationRepository = conversationRepository;
        this.conversationMapper = conversationMapper;
        this.contactServiceClient = contactServiceClient;
        this.teamInboxRepository = teamInboxRepository;
        this.teamInboxChannelMappingRepository = teamInboxChannelMappingRepository;
    }

    @Transactional
    public ConversationDetailResponse createConversation(ConversationRequest rq) {
        LocalDateTime now = LocalDateTime.now();

        boolean hasAgent = rq.getAssignedAgentId() != null && !rq.getAssignedAgentId().trim().isEmpty();
        ConversationStatus initialStatus = hasAgent ? ConversationStatus.AGENT_HANDLED
                : ConversationStatus.PENDING_AGENT;
        StateTrigger trigger = hasAgent ? StateTrigger.AGENT_TAKE_OVER : StateTrigger.CUSTOMER_NEW_MESSAGE;

        Conversation conversation = Conversation.builder()
                .tenantId(rq.getTenantId())
                .contactId(rq.getContactId())
                .channelType(rq.getChannelType())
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

        Map<String, ContactResponse> contactMap = contactServiceClient.getContactsByIds(
                saved.getContactId() == null ? List.of() : List.of(saved.getContactId()));
        return enrichConversationDetailResponse(saved, contactMap);
    }

    public ConversationDetailResponse getConversationById(String conversationId) {
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));

        Map<String, ContactResponse> contactMap = contactServiceClient.getContactsByIds(
                conversation.getContactId() == null ? List.of() : List.of(conversation.getContactId()));
        return enrichConversationDetailResponse(conversation, contactMap);
    }

    private Map<String, ContactResponse> fetchContactMap(Set<String> contactIds) {
        try {
            return contactServiceClient.getContactsByIds(contactIds);
        } catch (Exception e) {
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
        Page<Conversation> conversationPage = conversationRepository
                .findByAssignedAgentIdOrderByLastMessageSentAtDesc(agentId, pageable);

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
            response.setContactCompany(contact.getCompany());
            response.setContactType(contact.getType());
            response.setContactStatus(contact.getStatus());
            response.setContactLastActivityAt(contact.getLastActivityAt());
        } else {
            response.setContactName(resolveFallbackContactName(conversation.getContactId()));
        }

        if (conversation.getInbox() != null) {
            response.setInboxId(conversation.getInbox().getId());
            response.setInboxName(conversation.getInbox().getName());
        }
        return response;
    }

    private String resolveContactName(ContactResponse contact) {
        if (contact.getName() != null && !contact.getName().isBlank()) {
            return contact.getName();
        }

        if (contact.getEmail() != null && !contact.getEmail().isBlank()) {
            return contact.getEmail();
        }

        if (contact.getPhone() != null && !contact.getPhone().isBlank()) {
            return contact.getPhone();
        }

        return resolveFallbackContactName(contact.getId());
    }

    private String resolveFallbackContactName(String contactId) {
        return "Khach hang" + (contactId != null && !contactId.isBlank() ? " " + contactId : "");
    }

    public Object getConversationsByInbox(String tenantId, String inboxId, Integer page, int size) {
        if (page != null) {
            Pageable pageable = PageRequest.of(page, size);
            Page<Conversation> conversationPage = (tenantId != null && !tenantId.isBlank())
                    ? conversationRepository.findByTenantIdAndInboxIdPaged(tenantId, inboxId, pageable)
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
    public void markAsRead(String id) {
        Conversation conversation = conversationRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));

        conversation.setUnreadCount(0);
        conversationRepository.save(conversation);
    }

    @Transactional
    public void markAsUnRead(String id) {
        Conversation conversation = conversationRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));

        if (conversation.getUnreadCount() == null || conversation.getUnreadCount() <= 0) {
            conversation.setUnreadCount(1);
        }
        conversationRepository.save(conversation);
    }

    @Transactional
    public String getOrCreateActiveConversation(String contactId, String channelType, String tenantId,
            String channelId) {
        List<Conversation> activeList = conversationRepository.findActiveConversationsByContactId(contactId);
        if (!activeList.isEmpty()) {
            Conversation existing = activeList.get(0);
            boolean needSave = false;

            if ((existing.getTenantId() == null || existing.getTenantId().isBlank()) && tenantId != null
                    && !tenantId.isBlank()) {
                existing.setTenantId(tenantId);
                needSave = true;
            }

            if (existing.getInbox() == null && channelId != null && !channelId.isBlank()) {
                TeamInbox mappedInbox = teamInboxChannelMappingRepository.findByChannelId(channelId)
                        .map(TeamInboxChannelMapping::getInbox)
                        .orElseGet(() -> teamInboxRepository.findByTenantIdAndIsDefaultTrue(tenantId).orElse(null));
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

        LocalDateTime now = LocalDateTime.now();

        TeamInbox targetInbox = null;
        if (channelId != null && !channelId.isBlank()) {
            targetInbox = teamInboxChannelMappingRepository.findByChannelId(channelId)
                    .map(TeamInboxChannelMapping::getInbox)
                    .orElseGet(() -> teamInboxRepository.findByTenantIdAndIsDefaultTrue(tenantId).orElse(null));
        } else if (tenantId != null && !tenantId.isBlank()) {
            targetInbox = teamInboxRepository.findByTenantIdAndIsDefaultTrue(tenantId).orElse(null);
        }

        Conversation newConv = Conversation.builder()
                .tenantId(tenantId)
                .contactId(contactId)
                .channelType(channelType != null ? channelType : "WEB_WIDGET")
                .inbox(targetInbox)
                .status(ConversationStatus.PENDING_AGENT)
                .unreadCount(0)
                .isSpam(false)
                .createdAt(now)
                .updatedAt(now)
                .build();

        Conversation saved = conversationRepository.save(newConv);
        return saved.getId();
    }

    public InboxSidebarSummaryResponse getSidebarSummary(String memberId, String tenantId) {
        InboxSidebarSummaryResponse summary = new InboxSidebarSummaryResponse();
        summary.addCount("assignedToMe", conversationRepository.countAssignedToMe(memberId));
        summary.addCount("unassigned",
                tenantId != null ? conversationRepository.countUnassignedByTenantId(tenantId) : 0);
        summary.addCount("allConversations", conversationRepository.countAllActive(tenantId));
        summary.addCount("needsInput", conversationRepository.countNeedsTeammateInput());
        summary.addCount("slaWarning", 2);

        summary.setTeamInboxes(teamInboxRepository.findByMemberIdAndIsArchivedFalse(memberId));
        return summary;
    }

    @Transactional
    public String createOrRouteConversation(String tenantId, String channelId, String customerContactId,
            String channelType) {
        System.out.println("tenantId=" + tenantId + " channelId=" + channelId + " customerContactId="
                + customerContactId + " channelType=" + channelType);

        List<Conversation> activeList = conversationRepository.findActiveConversationsByContactId(customerContactId);
        if (!activeList.isEmpty()) {
            return activeList.get(0).getId();
        }

        String finalChannelType = (channelType != null && !channelType.isBlank()) ? channelType : "WEB_WIDGET";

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
                .status(ConversationStatus.PENDING_AGENT)
                .inbox(targetInbox)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        Conversation savedConversation = conversationRepository.save(conversation);
        log.info("🎯 Successfully routed Conversation id={} to Inbox={}",
                savedConversation.getId(),
                targetInbox != null ? targetInbox.getName() : "Unassigned");
        return savedConversation.getId();
    }

    @Transactional(readOnly = true)
    public List<ConversationListResponse> getUnassignedConversations(String tenantId) {
        List<Conversation> conversations = conversationRepository.findUnassignedConversationsByTenantId(tenantId);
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
    public ConversationPageResponse getUnassignedConversationsPaged(String tenantId,String memberId, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Conversation> conversationPage;
        if (memberId != null && !memberId.isBlank()) {
            conversationPage = conversationRepository.findUnassignedConversationsByTenantIdAndMemberId(tenantId, memberId, pageable);
        } else {
            // Nếu không có memberId (Admin/Owner xem toàn bộ Workspace)
            conversationPage = conversationRepository.findUnassignedConversationsByTenantId(tenantId, pageable);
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
    public ConversationPageResponse getConvesationResolved(String tenantId, int page, int size) {
        Pageable pageable=PageRequest.of(page, size);
        Page<Conversation> conversationPage=conversationRepository.findByTenantIdAndStatus_Resolved(tenantId,pageable);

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
        Pageable pageable=PageRequest.of(page, size);
        Page<Conversation> conversationPage=conversationRepository.findByTenantIdAndisSpam(tenantId,pageable);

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
        Pageable pageable=PageRequest.of(page, size);
        Page<Conversation> conversationPage=conversationRepository.getAllConversationActive(tenantId,pageable);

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
    @Transactional
    public ConversationDetailResponse assignAgent(String conversationId, String agentId) {
        Conversation conversation =conversationRepository.findById(conversationId).orElseThrow(()->new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));
        LocalDateTime now = LocalDateTime.now();
        conversation.setAssignedAgentId(agentId);
        conversation.setUpdatedAt(now);
        if(agentId != null && !agentId.isBlank()) {
            if(conversation.getStatus()==ConversationStatus.PENDING_AGENT||conversation.getStatus()==ConversationStatus.BOT_HANDLED){
                conversation.setStatus(ConversationStatus.AGENT_HANDLED);
            }

        }else {
            conversation.setStatus(ConversationStatus.PENDING_AGENT);
        }
        Conversation saved=conversationRepository.save(conversation);
        Map<String, ContactResponse> contactMap = fetchContactMap(
                saved.getContactId() == null ? Set.of() : Set.of(saved.getContactId())
        );
        return enrichConversationDetailResponse(saved, contactMap);


    }



}
