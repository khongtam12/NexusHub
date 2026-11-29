package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.ChangeTicketTypeRequest;
import iuh.fit.conversationservice.dto.request.UpdateTicketRequest;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.TicketResponse;
import iuh.fit.conversationservice.model.TicketPriority;
import iuh.fit.conversationservice.service.ConversationService;
import iuh.fit.conversationservice.service.InboxAccessService;
import iuh.fit.conversationservice.service.SlaSummaryService;
import iuh.fit.conversationservice.service.TicketService;
import iuh.fit.conversationservice.service.TicketSummaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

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
    private final iuh.fit.conversationservice.service.access.ConversationVisibility visibility;

    @GetMapping
    public ApiResponse<?> list(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String typeId,
            @RequestParam(required = false) TicketPriority priority,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        var viewer = visibility.viewer(tenantId, userId);
        Object result = "ALL_CONVERSATIONS".equals(
                iuh.fit.conversationservice.service.access.ConversationVisibility.scope(viewer.member()))
                ? conversationService.buildConversationPage(
                        ticketSummaryService.ticketConversationIds(tenantId, new InboxAccessService.Requester(null, true),
                                status, typeId, priority, page, size))
                : conversationService.scopedPage(viewer.visible().and(ticketSummaryService.ticketScope(status, typeId, priority)), page, size);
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

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id) {
        ticketService.delete(tenantId, userId, id);
        return ApiResponse.noContent();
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
