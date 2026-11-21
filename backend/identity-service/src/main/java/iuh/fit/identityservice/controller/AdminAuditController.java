package iuh.fit.identityservice.controller;

import iuh.fit.identityservice.dto.response.AdminAuditLogResponse;
import iuh.fit.identityservice.dto.response.ApiResponse;
import iuh.fit.identityservice.dto.response.PageResponse;
import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.service.AdminAuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/admin/audit-logs")
@RequiredArgsConstructor
public class AdminAuditController {

    private static final int MAX_PAGE_SIZE = 100;

    private final AdminAuditService auditService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<AdminAuditLogResponse>>> search(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String actorUserId,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) AdminAuditAction action,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        PageRequest pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<AdminAuditLog> result = auditService.search(query, actorUserId, targetId, action, from, to, pageable);
        return ResponseEntity.ok(ApiResponse.success(
                PageResponse.of(result, AdminAuditLogResponse::from)));
    }
}
