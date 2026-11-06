package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.CreateTicketRequest;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.TicketResponse;
import iuh.fit.conversationservice.service.TicketService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** Ticket của một hội thoại. Chuyển thành ticket cần inbox:reply_conversations (api-gateway). */
@RestController
@RequestMapping("/api/v1/conversations/{conversationId}/ticket")
@RequiredArgsConstructor
public class ConversationTicketController {

    private static final String TENANT_HEADER = "X-Tenant-Id";
    private static final String USER_HEADER = "X-User-Id";

    private final TicketService ticketService;

    /** data = null nếu hội thoại chưa là ticket. */
    @GetMapping
    public ApiResponse<TicketResponse> get(@RequestHeader(TENANT_HEADER) String tenantId, @PathVariable String conversationId) {
        return ApiResponse.success(ticketService.getByConversation(tenantId, conversationId));
    }

    @PostMapping
    public ApiResponse<TicketResponse> create(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String conversationId,
            @RequestBody CreateTicketRequest request) {
        return ApiResponse.created(ticketService.create(tenantId, userId, conversationId, request));
    }
}
