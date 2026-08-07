package iuh.fit.membershipservice.client;

import iuh.fit.membershipservice.dto.request.AssignMemberInboxesRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Optional;

@FeignClient(name = "conversation-service", url = "${conversation.service.base-url}")
public interface ConversationClient {
    @PostMapping("/api/v1/team-inboxes/members/assign")
    Optional<?> assignMemberToInboxes(@RequestBody AssignMemberInboxesRequest request);
}
