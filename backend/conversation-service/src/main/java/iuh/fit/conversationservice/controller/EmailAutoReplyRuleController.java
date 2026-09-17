package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.EmailAutoReplyRuleRequest;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.service.EmailAutoReplyRuleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/email/auto-reply-rules")
@RequiredArgsConstructor
public class EmailAutoReplyRuleController {

    private final EmailAutoReplyRuleService service;

    @GetMapping
    public ApiResponse<?> search(
            @RequestParam String tenantId,
            @RequestParam(required = false, defaultValue = "") String search,
            @RequestParam(required = false) Boolean enabled,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return ApiResponse.success(
                service.searchRule(tenantId, search, enabled, page, size)
        );
    }

    @PostMapping
    public ApiResponse<?> create(@Valid @RequestBody EmailAutoReplyRuleRequest request) {
        return ApiResponse.created(service.create(request));
    }

    @PutMapping("/{id}")
    public ApiResponse<?> update(
            @PathVariable String id,
            @Valid @RequestBody EmailAutoReplyRuleRequest request
    ) {
        return ApiResponse.success(service.update(id, request));
    }

    @PatchMapping("/{id}/toggle")
    public ApiResponse<?> toggle(
            @PathVariable String id,
            @RequestParam String tenantId,
            @RequestParam boolean enabled
    ) {
        return ApiResponse.success(service.toggle(id, tenantId, enabled));
    }
    @DeleteMapping("/{id}")
    public ApiResponse<?> delete(@PathVariable String id){
        service.delete(id);
        return ApiResponse.noContent();
    }
}
