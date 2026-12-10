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
import iuh.fit.conversationservice.service.TicketSummaryService;
import iuh.fit.conversationservice.service.SlaSummaryService;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import iuh.fit.conversationservice.service.access.ConversationVisibility;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.StateTrigger;
import org.springframework.data.jpa.domain.Specification;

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
    private final ConversationVisibility visibility;

    public ConversationController(ConversationService conversationService, EmailReplyService emailReplyService,
            AgentStatusService agentStatusService, SlaSummaryService slaSummaryService,
            TicketSummaryService ticketSummaryService, CampaignNameResolver campaignNameResolver,
            ConversationVisibility visibility) {
        this.conversationService = conversationService;
        this.emailReplyService = emailReplyService;
        this.agentStatusService = agentStatusService;
        this.slaSummaryService = slaSummaryService;
        this.ticketSummaryService = ticketSummaryService;
        this.campaignNameResolver = campaignNameResolver;
        this.visibility = visibility;
    }

    private static Specification<Conversation> status(ConversationStatus status) {
        return (c, q, cb) -> cb.equal(c.get("status"), status);
    }

    private static Specification<Conversation> active() {
        return (c, q, cb) -> cb.notEqual(c.get("status"), ConversationStatus.RESOLVED);
    }

    private static Specification<Conversation> unassigned() {
        return status(ConversationStatus.PENDING_AGENT).and((c, q, cb) -> cb.isNull(c.get("assignedAgentId")));
    }

    private static Specification<Conversation> notSpam() {
        return (c, q, cb) -> cb.or(cb.isNull(c.get("isSpam")), cb.isFalse(c.get("isSpam")));
    }

    private static Specification<Conversation> escalated() {
        return active().and(notSpam()).and((c, q, cb) -> cb.isNotNull(c.get("lastHandoffAt")));
    }

    private ConversationVisibility.Viewer viewerForPath(String tenant, String selectedTenant, String user) {
        if (!tenant.equals(selectedTenant)) throw new AppException(ErrorCode.TENANT_ACCESS_DENIED);
        return visibility.viewer(selectedTenant, user);
    }

    @PostMapping
    public ApiResponse<ConversationDetailResponse> createConversation(@RequestBody ConversationRequest rq)
            throws JsonProcessingException {
        ConversationDetailResponse response = conversationService.createConversation(rq);
        return ApiResponse.created(response);
    }

    @GetMapping("/{id}")
    public ApiResponse<ConversationDetailResponse> getConversationById(@PathVariable String id,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {
        // Existing private service clients do not send a staff identity.
        if (userId != null) visibility.requireVisible(tenantId, userId, id);
        return ApiResponse.success(campaignNameResolver.attach((ConversationDetailResponse) enrich(
                conversationService.getConversationById(id, tenantId))));
    }

    @GetMapping("/{id}/channel-sendability")
    public ApiResponse<ConversationChannelSendabilityResponse> getChannelSendability(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenant, @RequestHeader("X-User-Id") String user) {
        visibility.requireVisible(tenant, user, id);
        return ApiResponse.success(conversationService.getConversationChannelSendability(id));
    }

    @GetMapping("/{id}/recent")
    public ApiResponse<ConversationPageResponse> getRecentConversations(
            @PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "5") int size) {
        visibility.requireVisible(tenantId, user, id);
        return ApiResponse.success(conversationService.scopedRecent(id, visibility.viewer(tenantId, user), page, size));
    }

    @GetMapping
    public ApiResponse<?> getAllConversationByAgentID(
            @RequestHeader("X-Tenant-Id") String tenant,
            @RequestHeader("X-User-Id") String user,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "15") int size) {
        var viewer = visibility.viewer(tenant, user);
        var result = conversationService.scopedPage(viewer.visible().and(viewer.assignedToViewer())
                .and(status(ConversationStatus.AGENT_HANDLED)), page == null ? 0 : page, size);
        return ApiResponse.success(page == null ? enrich(result.getConversations()) : enrich(result));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<ConversationDetailResponse> updateStatus(
            @PathVariable String id,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestBody UpdateConversationStatusRequest rq) {
        boolean staffAction = userId != null && !userId.isBlank();
        if (staffAction) {
            if (rq.getToStatus() == ConversationStatus.BOT_HANDLED && rq.getTrigger() == StateTrigger.AGENT_RETURN_TO_BOT) {
                visibility.requireReplyMember(tenantId, userId, id);
            } else {
                visibility.requireVisible(tenantId, userId, id);
            }
        }
        for (int attempt = 1;; attempt++) {
            try {
                return ApiResponse.success(staffAction
                        ? conversationService.updateStatusAsAgent(tenantId, id, rq)
                        : conversationService.updateStatus(id, rq));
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
            @RequestHeader("X-Tenant-Id") String headerTenantId,
            @RequestHeader("X-User-Id") String user) {
        var viewer = visibility.viewer(headerTenantId, user);
        var base = viewer.visible();
        var mine = base.and(viewer.assignedToViewer()).and(status(ConversationStatus.AGENT_HANDLED));
        InboxSidebarSummaryResponse summary = new InboxSidebarSummaryResponse();
        conversationService.addScopedSidebarMetadata(summary, viewer);
        summary.addCount("assignedToMe", Math.toIntExact(conversationService.scopedCount(mine)));
        summary.addCount("unassigned", Math.toIntExact(conversationService.scopedCount(base.and(unassigned()))));
        summary.addCount("allConversations", Math.toIntExact(conversationService.scopedCount(base.and(active()))));
        summary.addCount("needsInput", Math.toIntExact(conversationService.scopedCount(base.and(notSpam())
                .and(status(ConversationStatus.BOT_HANDLED)))));
        // Đếm theo tenant gateway đã xác thực (header), không tin tenantId trên query.
        summary.addCount("slaWarning", Math.toIntExact(conversationService.scopedCount(base.and(slaSummaryService.warningScope()))));
        summary.addCount("tickets", Math.toIntExact(conversationService.scopedCount(
                base.and(ticketSummaryService.ticketScope(null, null, null)))));
        for (InboxChannelView view : InboxChannelView.values()) {
            summary.addCount(view.getKey(), Math.toIntExact(conversationService.scopedCount(
                    mine.and((c, q, cb) -> c.get("channelType").in(view.getChannelTypes())))));
        }
        summary.addCount("escalated", Math.toIntExact(conversationService.scopedCount(base.and(escalated()))));
        return ResponseEntity.ok(summary);
    }

    @GetMapping("/needs-input")
    public ApiResponse<?> getNeedsTeammateInputConversations(
            @RequestHeader("X-Tenant-Id") String headerTenantId,
            @RequestHeader("X-User-Id") String user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(enrich(conversationService.scopedPage(visibility.viewer(headerTenantId, user)
                .visible().and(status(ConversationStatus.BOT_HANDLED)).and(notSpam()), page, size)));
    }

    @GetMapping("/escalated")
    public ApiResponse<?> getEscalatedConversations(
            @RequestHeader("X-Tenant-Id") String headerTenantId,
            @RequestHeader("X-User-Id") String user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(enrich(conversationService.scopedPage(visibility.viewer(headerTenantId, user)
                .visible().and(escalated()), page, size)));
    }

    @GetMapping("/channel-view/{view}")
    public ApiResponse<?> getChannelViewConversations(
            @PathVariable String view,
            @RequestHeader("X-Tenant-Id") String headerTenantId,
            @RequestHeader("X-User-Id") String user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        var viewer = visibility.viewer(headerTenantId, user);
        var channels = InboxChannelView.fromKey(view).getChannelTypes();
        return ApiResponse.success(enrich(conversationService.scopedPage(viewer.visible().and(viewer.assignedToViewer())
                .and(status(ConversationStatus.AGENT_HANDLED)).and((c, q, cb) -> c.get("channelType").in(channels)),
                page, size)));
    }

    @GetMapping("/unassigned")
    public ApiResponse<?> getUnassignedConversations(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String user,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "15") int size) {
        var result = conversationService.scopedPage(visibility.viewer(tenantId, user).visible().and(unassigned()),
                page == null ? 0 : page, size);
        return ApiResponse.success(page == null ? enrich(result.getConversations()) : enrich(result));
    }

    @GetMapping("/tenant/{tenantId}/unassigned")
    public ApiResponse<?> getUnassignedConversationsByTenant(
            @PathVariable String tenantId,
            @RequestHeader("X-Tenant-Id") String selectedTenant,
            @RequestHeader("X-User-Id") String userId,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "15") int size) {
        int pageNum = page != null ? page : 0;
        return ApiResponse
                .success(enrich(conversationService.scopedPage(viewerForPath(tenantId, selectedTenant, userId).visible()
                        .and(unassigned()), pageNum, size)));
    }

    @GetMapping("/inbox/{inboxId}")
    public ApiResponse<?> getConversationsByInbox(
            @PathVariable String inboxId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(enrich(conversationService.scopedPage(visibility.viewer(tenantId, user)
                .visible().and((c, q, cb) -> cb.equal(c.get("inbox").get("id"), inboxId)), page, size)));
    }

    @GetMapping("/tenant/{tenantId}/resolved")
    public ApiResponse<?> getResolvedConversationsByTenant(
            @PathVariable String tenantId,
            @RequestHeader("X-Tenant-Id") String selectedTenant,
            @RequestHeader("X-User-Id") String user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(conversationService.scopedPage(viewerForPath(tenantId, selectedTenant, user)
                .visible().and(status(ConversationStatus.RESOLVED)), page, size));
    }

    @GetMapping("/tenant/{tenantId}/spam")
    public ApiResponse<?> getIsSpamConversationsByTenant(
            @PathVariable String tenantId,
            @RequestHeader("X-Tenant-Id") String selectedTenant,
            @RequestHeader("X-User-Id") String user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(conversationService.scopedPage(viewerForPath(tenantId, selectedTenant, user)
                .visible().and((c, q, cb) -> cb.isTrue(c.get("isSpam"))), page, size));
    }

    @GetMapping("/tenant/{tenantId}/active")
    public ApiResponse<?> getAllConversationsActive(
            @PathVariable String tenantId,
            @RequestHeader("X-Tenant-Id") String selectedTenant,
            @RequestHeader("X-User-Id") String user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(enrich(conversationService.scopedPage(viewerForPath(tenantId, selectedTenant, user)
                .visible().and(active()), page, size)));
    }

    /** View SLA Warning: hội thoại có mục tiêu sắp trễ hoặc đã trễ, hạn sớm nhất trước (gateway: inbox:view_management). */
    @GetMapping("/tenant/{tenantId}/sla-warning")
    public ApiResponse<?> getSlaWarningConversations(
            @PathVariable String tenantId,
            @RequestHeader("X-Tenant-Id") String headerTenantId,
            @RequestHeader("X-User-Id") String user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        if (!tenantId.equals(headerTenantId)) {
            throw new AppException(ErrorCode.TENANT_ACCESS_DENIED);
        }
        if (!"ALL_CONVERSATIONS".equals(ConversationVisibility.scope(visibility.viewer(tenantId, user).member()))) {
            return ApiResponse.success(enrich(conversationService.scopedPage(
                    visibility.viewer(tenantId, user).visible().and(slaSummaryService.warningScope()), page, size)));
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
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(conversationService.getMentions(visibility.viewer(tenantId, user), page, size));
    }

    @PutMapping("/mentions/{mentionId}/read")
    public ApiResponse<Void> markMentionAsRead(@PathVariable String mentionId) {
        conversationService.markMentionAsRead(mentionId);
        return ApiResponse.success(null);
    }

    @GetMapping("/mentions/unread-count")
    public ApiResponse<Long> getUnreadMentionCount(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String user) {
        return ApiResponse.success(conversationService.scopedUnreadMentions(visibility.viewer(tenantId, user)));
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
