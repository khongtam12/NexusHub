package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.ConversationRequest;
import iuh.fit.conversationservice.dto.request.UpdateConversationStatusRequest;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.dto.response.ConversationListResponse;
import iuh.fit.conversationservice.service.ConversationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/conversations")
public class ConversationController {
    private final ConversationService conversationService;

    public ConversationController(ConversationService conversationService) {
        this.conversationService = conversationService;
    }

    @PostMapping
    public ApiResponse<ConversationDetailResponse> createConversation(@RequestBody ConversationRequest rq) {
        ConversationDetailResponse response = conversationService.createConversation(rq);
        return ApiResponse.created(response);
    }

    @GetMapping("/{id}")
    public ApiResponse<ConversationDetailResponse> getConversationById(@PathVariable String id,
            @RequestHeader("X-Tenant-Id") String tenantId) {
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
    public ApiResponse<Void> markAsRead(@PathVariable String id) {
        conversationService.markAsRead(id);
        return ApiResponse.success(null);
    }
    @PutMapping("/{id}/unread")
    public ApiResponse<Void> markAsUnRead(@PathVariable String id) {
        conversationService.markAsUnRead(id);
        return ApiResponse.success(null);
    }
    @PostMapping("/public/active")
    public ResponseEntity<String> getOrCreateActiveConversation(
            @RequestParam String contactId,
            @RequestParam(required = false, defaultValue = "WEB_WIDGET") String channelType
    ) {
        String conversationId = conversationService.getOrCreateActiveConversation(contactId, channelType);
        return ResponseEntity.ok(conversationId);
    }
}
