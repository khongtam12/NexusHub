package iuh.fit.identityservice.service;

import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.security.AdminActor;
import jakarta.persistence.criteria.Predicate;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminAuditService {

    private static final int MAX_USER_AGENT_LENGTH = 255;

    private final AdminAuditLogRepository auditLogRepository;

    /**
     * Ghi vết một hành động admin. Gọi trong cùng transaction với hành động nghiệp vụ
     * để không mất vết khi giao dịch bị cuộn lại vì lỗi.
     */
    public AdminAuditLog record(AdminAuditLog entry, AdminActor actor) {
        entry.setActorUserId(actor.userId());
        entry.setActorEmail(actor.email());
        entry.setActorRole(actor.systemRole());
        entry.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC));

        HttpServletRequest request = currentRequest();
        if (request != null) {
            if (entry.getIpAddress() == null) {
                entry.setIpAddress(clientIp(request));
            }
            if (entry.getUserAgent() == null) {
                entry.setUserAgent(truncate(request.getHeader("User-Agent")));
            }
        }

        return auditLogRepository.save(entry);
    }

    public Page<AdminAuditLog> search(String actorUserId, AdminAuditAction action,
            LocalDateTime from, LocalDateTime to, Pageable pageable) {
        return search(null, actorUserId, null, action, from, to, pageable);
    }

    public Page<AdminAuditLog> search(String actorUserId, String targetId, AdminAuditAction action,
            LocalDateTime from, LocalDateTime to, Pageable pageable) {
        return search(null, actorUserId, targetId, action, from, to, pageable);
    }

    public Page<AdminAuditLog> search(String keyword, String actorUserId, String targetId, AdminAuditAction action,
            LocalDateTime from, LocalDateTime to, Pageable pageable) {
        return auditLogRepository.findAll(filter(keyword, actorUserId, targetId, action, from, to), pageable);
    }

    private Specification<AdminAuditLog> filter(String keyword, String actorUserId, String targetId,
            AdminAuditAction action, LocalDateTime from, LocalDateTime to) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (keyword != null && !keyword.isBlank()) {
                String pattern = "%" + keyword.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(cb.coalesce(root.get("actorEmail"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("targetId"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("reason"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("ipAddress"), "")), pattern)));
            }
            if (actorUserId != null && !actorUserId.isBlank()) {
                predicates.add(cb.equal(root.get("actorUserId"), actorUserId));
            }
            if (targetId != null && !targetId.isBlank()) {
                predicates.add(cb.equal(root.get("targetId"), targetId));
            }
            if (action != null) {
                predicates.add(cb.equal(root.get("action"), action));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest();
        }
        return null;
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_USER_AGENT_LENGTH ? value : value.substring(0, MAX_USER_AGENT_LENGTH);
    }
}
