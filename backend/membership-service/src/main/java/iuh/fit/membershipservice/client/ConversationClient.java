package iuh.fit.membershipservice.client;

import iuh.fit.membershipservice.dto.request.AssignMemberInboxesRequest;
import iuh.fit.membershipservice.dto.request.SyncMemberInboxesRequest;
import iuh.fit.membershipservice.dto.response.TeamInboxSummaryDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;
import java.util.Optional;

@FeignClient(name = "conversation-service", url = "${conversation.service.base-url}")
public interface ConversationClient {
    @PostMapping("/api/v1/team-inboxes/members/assign")
    Optional<?> assignMemberToInboxes(@RequestBody AssignMemberInboxesRequest request);

    @GetMapping("/api/v1/team-inboxes/tenant/{tenantId}/summaries")
    List<TeamInboxSummaryDto> getDetailedInboxesByTenant(@PathVariable("tenantId") String tenantId);

    @PutMapping("/api/v1/team-inboxes/members/{memberId}/sync")
    List<String> syncMemberInboxes(@PathVariable("memberId") String memberId,
            @RequestBody SyncMemberInboxesRequest request);
}
