package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.ChangeTicketTypeRequest;
import iuh.fit.conversationservice.dto.request.UpdateTicketRequest;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.TicketResponse;
import iuh.fit.conversationservice.model.TicketPriority;
import iuh.fit.conversationservice.service.ConversationService;
import iuh.fit.conversationservice.service.SlaSummaryService;
import iuh.fit.conversationservice.service.TicketService;
import iuh.fit.conversationservice.service.TicketSummaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * View Tickets (inbox:view_service_queue), sửa ticket (inbox:reply_conversations) và đổi loại ticket
 * (inbox:change_ticket_type). Permission do api-gateway kiểm tra; tenant lấy từ header.
 */
@RestController
@RequestMapping("/api/v1/tickets")
@RequiredArgsConstructor
public class TicketController {

    private static final String TENANT_HEADER = "X-Tenant-Id";
    private static final String USER_HEADER = "X-User-Id";

    private final TicketService ticketService;
    private final TicketSummaryService ticketSummaryService;
    private final SlaSummaryService slaSummaryService;
    private final ConversationService conversationService;

    /**
     * Trang hội thoại là ticket, ticket gấp lên trước. status: OPEN (mặc định), ALL, hoặc một trạng thái.
     * Trả cùng dạng với các view hội thoại khác (kèm SLA và ticket).
     */
    @GetMapping
    public ApiResponse<?> list(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String typeId,
            @RequestParam(required = false) TicketPriority priority,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        Object result = conversationService.buildConversationPage(
                ticketSummaryService.ticketConversationIds(tenantId, status, typeId, priority, page, size));
        return ApiResponse.success(ticketSummaryService.attach(slaSummaryService.attach(result)));
    }

    @PatchMapping("/{id}")
    public ApiResponse<TicketResponse> update(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id,
            @RequestBody UpdateTicketRequest request) {
        return ApiResponse.success(ticketService.update(tenantId, userId, id, request));
    }

    @PutMapping("/{id}/type")
    public ApiResponse<TicketResponse> changeType(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id,
            @RequestBody ChangeTicketTypeRequest request) {
        return ApiResponse.success(ticketService.changeType(tenantId, userId, id, request));
    }
}
