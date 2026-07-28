package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.ConversationRequest;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.dto.response.ConversationListResponse;
import iuh.fit.conversationservice.service.ConversationService;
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
    public ApiResponse<ConversationDetailResponse> getConversationById(@PathVariable String id) {
        return ApiResponse.success(conversationService.getConversationById(id));
    }

    @GetMapping
    public ApiResponse<List<ConversationListResponse>> getAllConversationByAgentID(@RequestParam String agentId) {
        return ApiResponse.success(conversationService.getAllConversationsByAgentId(agentId));
    }
}
