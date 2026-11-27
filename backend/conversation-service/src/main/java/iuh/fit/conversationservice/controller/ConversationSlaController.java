package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.ConversationSlaResponse;
import iuh.fit.conversationservice.service.SlaClockService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** SLA của một hội thoại. Gỡ SLA cần inbox:remove_sla (api-gateway kiểm tra). */
@RestController
@RequestMapping("/api/v1/conversations/{conversationId}/sla")
@RequiredArgsConstructor
public class ConversationSlaController {

    private static final String TENANT_HEADER = "X-Tenant-Id";
    private static final String USER_HEADER = "X-User-Id";

    private final SlaClockService slaClockService;
    private final iuh.fit.conversationservice.service.access.ConversationVisibility visibility;

    /** data = null nếu hội thoại chưa từng được gắn SLA. */
    @GetMapping
    public ApiResponse<ConversationSlaResponse> get(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String user,
            @PathVariable String conversationId) {
        visibility.requireVisible(tenantId, user, conversationId);
        return ApiResponse.success(slaClockService.get(tenantId, conversationId));
    }

    @DeleteMapping
    public ApiResponse<ConversationSlaResponse> remove(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String conversationId) {
        return ApiResponse.success(slaClockService.remove(tenantId, conversationId, userId));
    }
}
