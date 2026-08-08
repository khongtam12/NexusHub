package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.dto.response.ContactResponse;
import iuh.fit.conversationservice.dto.request.ConversationRequest;
import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.dto.response.ConversationListResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.mapper.ConversationMapper;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.dto.response.ConversationPageResponse;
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

@Service
public class ConversationService {
    private final ConversationRepository conversationRepository;
    private final ConversationMapper conversationMapper;
    private final ContactServiceClient contactServiceClient;

    public ConversationService(
            ConversationRepository conversationRepository,
            ConversationMapper conversationMapper,
            ContactServiceClient contactServiceClient) {
        this.conversationRepository = conversationRepository;
        this.conversationMapper = conversationMapper;
        this.contactServiceClient = contactServiceClient;
    }

    @Transactional
    public ConversationDetailResponse createConversation(ConversationRequest rq) {
        LocalDateTime now = LocalDateTime.now();

        boolean hasAgent = rq.getAssignedAgentId() != null && !rq.getAssignedAgentId().trim().isEmpty();
        ConversationStatus initialStatus = hasAgent ? ConversationStatus.AGENT_HANDLED
                : ConversationStatus.PENDING_AGENT;
        StateTrigger trigger = hasAgent ? StateTrigger.AGENT_TAKE_OVER : StateTrigger.CUSTOMER_NEW_MESSAGE;

        Conversation conversation = Conversation.builder()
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
    @Transactional
    public int reassignContactId(String oldContactId, String newContactId) {
        return conversationRepository.reassignContactId(oldContactId, newContactId);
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
    public String getOrCreateActiveConversation(String contactId, String channelType) {
        List<Conversation> activeList = conversationRepository.findActiveConversationsByContactId(contactId);
        if (!activeList.isEmpty()) {
            return activeList.get(0).getId();
        }
        LocalDateTime now = LocalDateTime.now();
        Conversation newConv = Conversation.builder()
                .contactId(contactId)
                .channelType(channelType != null ? channelType : "WEB_WIDGET")
                .status(ConversationStatus.PENDING_AGENT) // Chờ agent tiếp nhận
                .unreadCount(0)
                .isSpam(false)
                .createdAt(now)
                .updatedAt(now)
                .build();
        Conversation saved = conversationRepository.save(newConv);
        return saved.getId();
    }
}
