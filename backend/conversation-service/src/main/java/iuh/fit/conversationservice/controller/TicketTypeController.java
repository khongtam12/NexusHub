package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.TicketTypeRequest;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.TicketTypeResponse;
import iuh.fit.conversationservice.service.FinTicketDefaultService;
import iuh.fit.conversationservice.service.TicketTypeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/ticket-types")
@RequiredArgsConstructor
public class TicketTypeController {

    private static final String TENANT_HEADER = "X-Tenant-Id";
    private static final String USER_HEADER = "X-User-Id";

    private final TicketTypeService typeService;
    private final FinTicketDefaultService finDefaultService;

    public record FinDefaultRequest(String typeId, Boolean createDefault) {}

    @GetMapping
    public ApiResponse<List<TicketTypeResponse>> list(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestParam(defaultValue = "false") boolean activeOnly) {
        return ApiResponse.success(typeService.list(tenantId, activeOnly));
    }

    @GetMapping("/fin-default")
    public ApiResponse<FinTicketDefaultService.FinDefaultResponse> getFinDefault(
            @RequestHeader(TENANT_HEADER) String tenantId) {
        return ApiResponse.success(finDefaultService.getDefault(tenantId));
    }

    @PutMapping("/fin-default")
    public ApiResponse<FinTicketDefaultService.FinDefaultResponse> setFinDefault(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @RequestBody(required = false) FinDefaultRequest request) {
        String typeId = request != null ? request.typeId() : null;
        boolean createDefault = request != null && Boolean.TRUE.equals(request.createDefault());
        return ApiResponse.success(finDefaultService.setDefault(tenantId, userId, typeId, createDefault));
    }

    @GetMapping("/{id}")
    public ApiResponse<TicketTypeResponse> get(@RequestHeader(TENANT_HEADER) String tenantId, @PathVariable String id) {
        return ApiResponse.success(typeService.get(tenantId, id));
    }

    @PostMapping
    public ApiResponse<TicketTypeResponse> create(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @RequestBody TicketTypeRequest request) {
        return ApiResponse.created(typeService.create(tenantId, userId, request));
    }

    @PutMapping("/{id}")
    public ApiResponse<TicketTypeResponse> update(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id,
            @RequestBody TicketTypeRequest request) {
        return ApiResponse.success(typeService.update(tenantId, userId, id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@RequestHeader(TENANT_HEADER) String tenantId, @PathVariable String id) {
        finDefaultService.clearIfMatches(tenantId, id);
        typeService.delete(tenantId, id);
        return ApiResponse.noContent();
    }
}
