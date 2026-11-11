package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.MacroRequest;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.MacroResponse;
import iuh.fit.conversationservice.dto.response.MacroVariableResponse;
import iuh.fit.conversationservice.model.MacroVisibility;
import iuh.fit.conversationservice.service.MacroService;
import iuh.fit.conversationservice.service.MacroVariableService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Macro: câu trả lời soạn sẵn kèm action.
 *
 * <p>Path tách /shared và /personal để api-gateway kiểm tra permission theo từng thao tác
 * (xem ActionPermissionRegistry). Tenant và người dùng lấy từ header do gateway gắn.</p>
 */
@RestController
@RequestMapping("/api/v1/macros")
@RequiredArgsConstructor
public class MacroController {

    private static final String TENANT_HEADER = "X-Tenant-Id";
    private static final String USER_HEADER = "X-User-Id";

    private final MacroService macroService;
    private final MacroVariableService variableService;

    /**
     * @param scoped  true khi gọi từ composer: lọc macro shared theo phạm vi {@code inboxId}
     * @param inboxId team inbox của conversation (bỏ trống nếu conversation chưa thuộc inbox nào)
     */
    @GetMapping
    public ApiResponse<List<MacroResponse>> list(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @RequestParam(defaultValue = "false") boolean scoped,
            @RequestParam(required = false) String inboxId,
            @RequestParam(required = false) MacroVisibility visibility,
            @RequestParam(required = false) String search) {
        return ApiResponse.success(macroService.list(tenantId, userId, scoped, inboxId, visibility, search));
    }

    @GetMapping("/variables")
    public ApiResponse<List<MacroVariableResponse>> variables() {
        return ApiResponse.success(variableService.list());
    }

    @GetMapping("/{id}")
    public ApiResponse<MacroResponse> get(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id) {
        return ApiResponse.success(macroService.get(tenantId, userId, id));
    }

    @PostMapping("/{id}/usage")
    public ApiResponse<Void> recordUsage(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id) {
        macroService.recordUsage(tenantId, userId, id);
        return ApiResponse.noContent();
    }

    // ---- Shared (gateway: inbox:create_macros / edit_macros / delete_macros)

    @PostMapping("/shared")
    public ApiResponse<MacroResponse> createShared(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @RequestBody MacroRequest request) {
        return ApiResponse.created(macroService.createShared(tenantId, userId, request));
    }

    @PutMapping("/shared/{id}")
    public ApiResponse<MacroResponse> updateShared(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id,
            @RequestBody MacroRequest request) {
        return ApiResponse.success(macroService.updateShared(tenantId, userId, id, request));
    }

    @DeleteMapping("/shared/{id}")
    public ApiResponse<Void> deleteShared(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id) {
        macroService.deleteShared(tenantId, userId, id);
        return ApiResponse.noContent();
    }

    // ---- Personal (gateway: inbox:personal_macros)

    @PostMapping("/personal")
    public ApiResponse<MacroResponse> createPersonal(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @RequestBody MacroRequest request) {
        return ApiResponse.created(macroService.createPersonal(tenantId, userId, request));
    }

    @PutMapping("/personal/{id}")
    public ApiResponse<MacroResponse> updatePersonal(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id,
            @RequestBody MacroRequest request) {
        return ApiResponse.success(macroService.updatePersonal(tenantId, userId, id, request));
    }

    @DeleteMapping("/personal/{id}")
    public ApiResponse<Void> deletePersonal(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id) {
        macroService.deletePersonal(tenantId, userId, id);
        return ApiResponse.noContent();
    }
}
