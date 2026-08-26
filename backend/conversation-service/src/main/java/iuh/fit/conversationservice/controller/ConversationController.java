package iuh.fit.conversationservice.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import iuh.fit.conversationservice.dto.request.AssignAgentRequest;
import iuh.fit.conversationservice.dto.request.ChangeConversationInboxRequest;
import iuh.fit.conversationservice.dto.request.ConversationRequest;
import iuh.fit.conversationservice.dto.request.UpdateConversationStatusRequest;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.dto.response.InboxSidebarSummaryResponse;
import iuh.fit.conversationservice.service.ConversationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/conversations")
public class ConversationController {
    private final ConversationService conversationService;

    public ConversationController(ConversationService conversationService) {
        this.conversationService = conversationService;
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
        return ApiResponse.success(conversationService.getConversationById(id, tenantId));
    }

    @GetMapping
    public ApiResponse<?> getAllConversationByAgentID(
            @RequestParam String agentId,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "15") int size) {
        if (page != null) {
            return ApiResponse.success(conversationService.getConversationsByAgentIdPaged(agentId, page, size));
        }
        return ApiResponse.success(conversationService.getAllConversationsByAgentId(agentId));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<ConversationDetailResponse> updateStatus(
            @PathVariable String id,
            @RequestBody UpdateConversationStatusRequest rq) {
        return ApiResponse.success(conversationService.updateStatus(id, rq));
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
            @RequestParam(required = false) String tenantId) {
        InboxSidebarSummaryResponse summary = conversationService.getSidebarSummary(memberId, tenantId);
        return ResponseEntity.ok(summary);
    }

    @GetMapping("/unassigned")
    public ApiResponse<?> getUnassignedConversations(
            @RequestParam String tenantId,
            @RequestParam(required = false) String memberId,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "15") int size) {
        if (page != null) {
            return ApiResponse
                    .success(conversationService.getUnassignedConversationsPaged(tenantId, memberId, page, size));
        }
        return ApiResponse.success(conversationService.getUnassignedConversations(tenantId));
    }

    @GetMapping("/tenant/{tenantId}/unassigned")
    public ApiResponse<?> getUnassignedConversationsByTenant(
            @PathVariable String tenantId,
            @RequestHeader("X-User-Id") String userId,
            @RequestParam(required = false) Integer page,
            @RequestParam(defaultValue = "15") int size) {
        int pageNum = page != null ? page : 0;
        return ApiResponse
                .success(conversationService.getSecureUnassignedConversationsPaged(tenantId, userId, pageNum, size));
    }

    @GetMapping("/inbox/{inboxId}")
    public ApiResponse<?> getConversationsByInbox(
            @PathVariable String inboxId,
            @RequestParam String tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.success(conversationService.getConversationsByInbox(tenantId, inboxId, page, size));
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
        return ApiResponse.success(conversationService.getAllConvesationActive(tenantId, page, size));
    }

    @PutMapping("/{id}/assign")
    public ApiResponse<ConversationDetailResponse> assignAgent(
            @PathVariable String id,
            @RequestBody AssignAgentRequest request) {
        return ApiResponse.success(conversationService.assignAgent(id, request.getAgentId(), request.getVersion()));
    }

    @PutMapping("/{id}/inbox")
    public ApiResponse<ConversationDetailResponse> changeConversationInbox(
            @PathVariable String id,
            @RequestBody ChangeConversationInboxRequest request) {
        return ApiResponse.success(conversationService.changeConversationInbox(id, request.getInboxId()));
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

    @PutMapping("/agent-status")
    public ApiResponse<Void> updateAgentStatus(
            @RequestParam String agentId,
            @RequestParam String status) {
        conversationService.updateAgentStatus(agentId, status);
        return ApiResponse.success(null);
    }

}
