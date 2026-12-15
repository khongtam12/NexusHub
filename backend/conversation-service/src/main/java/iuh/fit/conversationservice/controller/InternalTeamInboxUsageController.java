package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.repository.TeamInboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Read-only internal usage endpoint for workspace-service billing quota validation.
 */
@RestController
@RequestMapping("/api/v1/inboxes/internal/tenants")
@RequiredArgsConstructor
public class InternalTeamInboxUsageController {
    private final TeamInboxRepository teamInboxRepository;

    @GetMapping("/{tenantId}/usage")
    public ResponseEntity<Map<String, Long>> usage(@PathVariable String tenantId) {
        long activeTeamInboxes = teamInboxRepository.countByTenantIdAndIsArchivedFalse(tenantId);
        return ResponseEntity.ok(Map.of("activeTeamInboxes", Math.max(0L, activeTeamInboxes)));
    }
}

