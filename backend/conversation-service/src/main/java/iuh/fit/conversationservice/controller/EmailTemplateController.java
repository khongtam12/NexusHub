package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.EmailTemplatePreviewRequest;
import iuh.fit.conversationservice.dto.request.EmailTemplateRequest;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.model.AutoReplyScopeType;
import iuh.fit.conversationservice.model.AutoReplyTriggerType;
import iuh.fit.conversationservice.model.EmailTemplateType;
import iuh.fit.conversationservice.service.EmailTemplateService;
import iuh.fit.conversationservice.service.EmailTemplateVariableService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/email/templates")
@RequiredArgsConstructor
public class EmailTemplateController {

    private final EmailTemplateService service;
    private final EmailTemplateVariableService variableService;



    @PostMapping
    public ApiResponse<?> create(@Valid @RequestBody EmailTemplateRequest request) {
        return ApiResponse.created(
                service.create(request)
        );
    }

    @PutMapping("/{id}")
    public ApiResponse<?> update(
            @PathVariable String id,
            @Valid @RequestBody EmailTemplateRequest request
    ) {
        return ApiResponse.success(
                service.update(id, request)
        );
    }

    @PatchMapping("/{id}/toggle")
    public ApiResponse<?> toggle(
            @PathVariable String id,
            @RequestParam String tenantId,
            @RequestParam boolean active
    ) {
        return ApiResponse.success(
                service.toggle(id, tenantId, active)
        );
    }

    @DeleteMapping("/{id}")
    public ApiResponse<?> delete(
            @PathVariable String id,
            @RequestParam String tenantId
    ) {
        service.delete(id, tenantId);
        return ApiResponse.success(null);
    }

    @PostMapping("/preview")
    public ApiResponse<?> preview(@RequestBody EmailTemplatePreviewRequest request) {
        return ApiResponse.success(
                service.preview(request)
        );
    }
    @GetMapping("/stats")
    public ApiResponse<?> stats(@RequestParam String tenantId) {
        return ApiResponse.success(
                service.getStats(tenantId)
        );
    }

    @GetMapping("/variables")
    public ApiResponse<?> variables(
            @RequestParam(required = false) EmailTemplateType templateType,
            @RequestParam(required = false) AutoReplyTriggerType triggerType,
            @RequestParam(required = false) AutoReplyScopeType scopeType
    ) {
        return ApiResponse.success(
                variableService.list(templateType, triggerType, scopeType)
        );
    }

    /**
     * GET /email/templates/for-rule
     * Trả về danh sách template phù hợp khi tạo / sửa Auto Reply Rule.
     *
     * @param tenantId      (required)
     * @param triggerContext Rule's triggerType (HOLIDAY, ALWAYS, ...). Nếu null → trả về toàn bộ AUTO_REPLY active.
     */
    @GetMapping("/for-rule")
    public ApiResponse<?> forRule(
            @RequestParam String tenantId,
            @RequestParam(required = false) AutoReplyTriggerType triggerContext
    ) {
        return ApiResponse.success(
                service.listForRule(tenantId, triggerContext)
        );
    }

    @GetMapping
    public ApiResponse<?> list(
            @RequestParam String tenantId,
            @RequestParam(required = false) EmailTemplateType templateType,
            @RequestParam(required = false) AutoReplyTriggerType triggerContext,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false, defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return ApiResponse.success(
                service.listPage(
                        tenantId,
                        templateType,
                        triggerContext,
                        active,
                        search,
                        page,
                        size
                )
        );
    }
}
