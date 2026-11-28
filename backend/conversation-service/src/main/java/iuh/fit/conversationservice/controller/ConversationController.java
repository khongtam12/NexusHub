package iuh.fit.conversationservice.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import iuh.fit.conversationservice.dto.event.EmailOutboundEvent;
import iuh.fit.conversationservice.dto.request.*;
import iuh.fit.conversationservice.dto.response.AgentStatusResponse;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.ConversationChannelSendabilityResponse;
import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.dto.response.ConversationPageResponse;
import iuh.fit.conversationservice.dto.response.InboxSidebarSummaryResponse;
import iuh.fit.conversationservice.model.InboxChannelView;
import iuh.fit.conversationservice.outbound.service.CampaignNameResolver;
import iuh.fit.conversationservice.service.AgentStatusService;
import iuh.fit.conversationservice.service.ConversationService;
import iuh.fit.conversationservice.service.EmailReplyService;
import iuh.fit.conversationservice.service.InboxAccessService;
import iuh.fit.conversationservice.service.TicketSummaryService;
import iuh.fit.conversationservice.service.SlaSummaryService;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/conversations")
public class ConversationController {
    private static final int STATUS_UPDATE_MAX_ATTEMPTS = 3;
    private final ConversationService conversationService;
    private final EmailReplyService emailReplyService;
    private final AgentStatusService agentStatusService;
    private final SlaSummaryService slaSummaryService;
    private final TicketSummaryService ticketSummaryService;
    private final CampaignNameResolver campaignNameResolver;
    private final InboxAccessService inboxAccessService;

    public ConversationController(ConversationService conversationService, EmailReplyService emailReplyService,
            AgentStatusService agentStatusService, SlaSummaryService slaSummaryService,
            TicketSummaryService ticketSummaryService, CampaignNameResolver campaignNameResolver,
            InboxAccessService inboxAccessService) {
        this.conversationService = conversationService;
        this.emailReplyService = emailReplyService;
        this.agentStatusService = agentStatusService;
        this.slaSummaryService = slaSummaryService;
        this.ticketSummaryService = ticketSummaryService;
        this.campaignNameResolver = campaignNameResolver;
        this.inboxAccessService = inboxAccessService;
    }

    @PostMapping
    public ApiResponse<ConversationDetailResponse> createConversation(@RequestBody ConversationRequest rq)
            throws JsonProcessingException {
        ConversationDetailResponse response = conversationService.createConversation(rq);
        return ApiResponse.created(response);
    }

    @GetMapping("/{id}")
    public ApiResponse<ConversationDetailResponse> getConversationById(@PathVariable String id,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId) {
        return ApiResponse.success(campaignNameResolver.attach((ConversationDetailResponse) enrich(
                conversationService.getConversationById(id, tenantId))));
    }

    @GetMapping("/{id}/channel-sendability")
    public ApiResponse<ConversationChannelSendabilityResponse> getChannelSendability(@PathVariable String id) {
        return ApiResponse.success(conversationService.getConversationChannelSendability(id));
    }

    @GetMapping("/{id}/recent")
    public ApiResponse<ConversationPageResponse> getRecentConversations(
            @PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "5") int size) {
        return ApiResponse.success(conversationService.getRecentConversations(id, tenantId, page, size));
    }

    @GetMapping
    public ApiResponse<?> getAllConversationByAgentID(
            @RequestParam String agentId,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "15") int size) {
        if (page != null) {
            return ApiResponse.success(enrich(conversationService.getConversationsByAgentIdPaged(agentId, page, size)));
        }
        return ApiResponse.success(enrich(conversationService.getAllConversationsByAgentId(agentId)));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<ConversationDetailResponse> updateStatus(
            @PathVariable String id,
            @RequestBody UpdateConversationStatusRequest rq) {
        for (int attempt = 1;; attempt++) {
            try {
                return ApiResponse.success(conversationService.updateStatus(id, rq));
            } catch (ObjectOptimisticLockingFailureException e) {
                if (attempt >= STATUS_UPDATE_MAX_ATTEMPTS) {
                    throw e;
                }
            }
        }
    }

    @PutMapping("/{id}/read")
    public ApiResponse<Void> markAsRead(@PathVariable String id) throws JsonProcessingException {
        conversationService.markAsRead(id);
        return ApiResponse.success(null);
    }

    @PutMapping("/{id}/unread")
    public ApiResponse<Void> markAsUnRead(@PathVariable String id) throws JsonProcessingException {
        conversationService.markAsUnRead(id);
        return ApiResponse.success(null);
    }

    @PostMapping("/public/active")
    public ResponseEntity<String> getOrCreateActiveConversation(
            @RequestParam String contactId,
            @RequestParam(required = false, defaultValue = "WEB_WIDGET") String channelType,
            @RequestParam(value = "tenantId", required = false) String tenantId,
            @RequestParam(value = "channelId", required = false) String channelId) {
        String conversationId = conversationService.getOrCreateActiveConversation(contactId, channelType, tenantId,
                channelId);
        return ResponseEntity.ok(conversationId);
    }

    @GetMapping("/sidebar-summary/members/{memberId}")
    public ResponseEntity<InboxSidebarSummaryResponse> getSidebarSummary(
            @PathVariable("memberId") String memberId,
            @RequestParam(required = false) String tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {
        InboxSidebarSummaryResponse summary = conversationService.getSidebarSummary(memberId, tenantId);
        // Đếm theo tenant gateway đã xác thực (header), không tin tenantId trên query.
        summary.addCount("slaWarning", slaSummaryService.countWarning(headerTenantId != null ? headerTenantId : tenantId));
        summary.addCount("tickets", ticketSummaryService.countOpen(headerTenantId,
                headerTenantId == null || userId == null
                        ? new InboxAccessService.Requester(null, false)
                        : inboxAccessService.resolve(headerTenantId, userId)));
        for (InboxChannelView view : InboxChannelView.values()) {
            summary.addCount(view.getKey(), conversationService.countAssignedByChannelView(headerTenantId, memberId, view));
        }
        summary.addCount("escalated", conversationService.countEscalated(headerTenantId));
        return ResponseEntity.ok(summary);
    }

    @GetMapping("/needs-input")
    public ApiResponse<?> getNeedsTeammateInputConversations(
            @RequestHeader("X-Tenant-Id") String headerTenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(enrich(conversationService.getNeedsTeammateInputConversations(headerTenantId, page, size)));
    }

    @GetMapping("/escalated")
    public ApiResponse<?> getEscalatedConversations(
            @RequestHeader("X-Tenant-Id") String headerTenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(enrich(conversationService.getEscalatedConversations(headerTenantId, page, size)));
    }

    @GetMapping("/channel-view/{view}")
    public ApiResponse<?> getChannelViewConversations(
            @PathVariable String view,
            @RequestHeader("X-Tenant-Id") String headerTenantId,
            @RequestParam String agentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(enrich(conversationService.getAssignedConversationsByChannelView(
                headerTenantId, agentId, InboxChannelView.fromKey(view), page, size)));
    }

    @GetMapping("/unassigned")
    public ApiResponse<?> getUnassignedConversations(
            @RequestParam String tenantId,
            @RequestParam(required = false) String memberId,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "15") int size) {
        if (page != null) {
            return ApiResponse
                    .success(enrich(conversationService.getUnassignedConversationsPaged(tenantId, memberId, page, size)));
        }
        return ApiResponse.success(enrich(conversationService.getUnassignedConversations(tenantId)));
    }

    @GetMapping("/tenant/{tenantId}/unassigned")
    public ApiResponse<?> getUnassignedConversationsByTenant(
            @PathVariable String tenantId,
            @RequestHeader("X-User-Id") String userId,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "15") int size) {
        int pageNum = page != null ? page : 0;
        return ApiResponse
                .success(enrich(conversationService.getSecureUnassignedConversationsPaged(tenantId, userId, pageNum, size)));
    }

    @GetMapping("/inbox/{inboxId}")
    public ApiResponse<?> getConversationsByInbox(
            @PathVariable String inboxId,
            @RequestParam String tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(enrich(conversationService.getConversationsByInbox(tenantId, inboxId, page, size)));
    }

    @GetMapping("/tenant/{tenantId}/resolved")
    public ApiResponse<?> getResolvedConversationsByTenant(
            @PathVariable String tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(conversationService.getConvesationResolved(tenantId, page, size));
    }

    @GetMapping("/tenant/{tenantId}/spam")
    public ApiResponse<?> getIsSpamConversationsByTenant(
            @PathVariable String tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(conversationService.getConvesationIsSpam(tenantId, page, size));
    }

    @GetMapping("/tenant/{tenantId}/active")
    public ApiResponse<?> getAllConversationsActive(
            @PathVariable String tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(enrich(conversationService.getAllConvesationActive(tenantId, page, size)));
    }

    /** View SLA Warning: hội thoại có mục tiêu sắp trễ hoặc đã trễ, hạn sớm nhất trước (gateway: inbox:view_management). */
    @GetMapping("/tenant/{tenantId}/sla-warning")
    public ApiResponse<?> getSlaWarningConversations(
            @PathVariable String tenantId,
            @RequestHeader("X-Tenant-Id") String headerTenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        if (!tenantId.equals(headerTenantId)) {
            throw new AppException(ErrorCode.TENANT_ACCESS_DENIED);
        }
        return ApiResponse.success(enrich(
                conversationService.buildConversationPage(slaSummaryService.warningConversationIds(tenantId, page, size))));
    }

    @PutMapping("/{id}/assign")
    public ApiResponse<ConversationDetailResponse> assignAgent(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId,
            @PathVariable String id,
            @RequestBody AssignAgentRequest request) {
        return ApiResponse.success(
                conversationService.assignAgent(tenantId, userId, id, request.getAgentId(), request.getVersion()));
    }

    @PutMapping("/{id}/inbox")
    public ApiResponse<ConversationDetailResponse> changeConversationInbox(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id,
            @RequestBody ChangeConversationInboxRequest request) {
        return ApiResponse.success(conversationService.changeConversationInbox(tenantId, id, request.getInboxId()));
    }

    @GetMapping("/mentions")
    public ApiResponse<?> getMentions(
            @RequestParam String tenantId,
            @RequestParam String agentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(conversationService.getMentions(tenantId, agentId, page, size));
    }

    @PutMapping("/mentions/{mentionId}/read")
    public ApiResponse<Void> markMentionAsRead(@PathVariable String mentionId) {
        conversationService.markMentionAsRead(mentionId);
        return ApiResponse.success(null);
    }

    @GetMapping("/mentions/unread-count")
    public ApiResponse<Long> getUnreadMentionCount(
            @RequestParam String tenantId,
            @RequestParam String agentId) {
        return ApiResponse.success(conversationService.countUnreadMentions(tenantId, agentId));
    }

    @PutMapping("/{id}/mentions/read")
    public ApiResponse<Void> markConversationMentionsAsRead(
            @PathVariable("id") String id,
            @RequestParam String agentId) {
        conversationService.markConversationMentionsAsRead(id, agentId);
        return ApiResponse.success(null);
    }

    @GetMapping("/agent-status/me")
    public ApiResponse<AgentStatusResponse> getOwnAgentStatus(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId) {
        return ApiResponse.success(agentStatusService.getOwnStatus(tenantId, userId));
    }

    @PutMapping("/agent-status")
    public ApiResponse<AgentStatusResponse> updateAgentStatus(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId,
            @RequestParam(required = false) String agentId,
            @RequestParam String status) {
        return ApiResponse.success(agentStatusService.updateOwnStatus(tenantId, userId, agentId, status));
    }
    @PostMapping("/{conversationId}/email/reply")
    public ResponseEntity<?> reply(
            @PathVariable String conversationId,
            @Valid @RequestBody EmailReplyRequest request
    ) {
        EmailOutboundEvent event =
                emailReplyService.replyEmail(
                        conversationId,
                        request
                );

        return ResponseEntity.accepted().body(
                Map.of(
                        "status", "QUEUED",
                        "eventId", event.getEventId(),
                        "conversationId", conversationId
                )
        );
    }


    private Object enrich(Object result) {
        return ticketSummaryService.attach(slaSummaryService.attach(result));
    }
}
