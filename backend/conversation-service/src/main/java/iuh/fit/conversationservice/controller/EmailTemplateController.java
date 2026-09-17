package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.EmailTemplatePreviewRequest;
import iuh.fit.conversationservice.dto.request.EmailTemplateRequest;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.model.EmailTemplateType;
import iuh.fit.conversationservice.service.EmailTemplateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/email/templates")
@RequiredArgsConstructor
public class EmailTemplateController {

    private final EmailTemplateService service;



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

    @GetMapping
    public ApiResponse<?> list(
            @RequestParam String tenantId,
            @RequestParam(required = false) EmailTemplateType templateType,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false, defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return ApiResponse.success(
                service.listPage(
                        tenantId,
                        templateType,
                        active,
                        search,
                        page,
                        size
                )
        );
    }
}
