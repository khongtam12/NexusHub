package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.ConversationRequest;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.ConversationResponse;
import iuh.fit.conversationservice.service.ConversationService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/conversations")
public class ConversationController {
    private final ConversationService conversationService;

    public ConversationController(ConversationService conversationService) {
        this.conversationService = conversationService;
    }

    @PostMapping
    public ApiResponse<ConversationResponse> createConversation(@RequestBody ConversationRequest rq) {
        ConversationResponse response = conversationService.createConversation(rq);
        return ApiResponse.created(response);
    }

}
