package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.client.MembershipClient;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.repository.TeamInboxMemberRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class InboxAccessService {

    private final MembershipClient membershipClient;
    private final TeamInboxMemberRepository teamInboxMemberRepository;

    public record Requester(String memberId, boolean admin) {
        public boolean hasMemberId() {
            return memberId != null && !memberId.isBlank();
        }
    }

    public Requester resolve(String tenantId, String userId) {
        try {
            Map<String, Object> detail = membershipClient.getMemberDetail(tenantId, userId);
            if (detail != null) {
                Object id = detail.get("id");
                String role = detail.get("role") == null ? "" : detail.get("role").toString();
                return new Requester(id == null ? null : id.toString(),
                        "OWNER".equalsIgnoreCase(role) || "ADMIN".equalsIgnoreCase(role));
            }
        } catch (Exception e) {
            log.warn("Could not resolve member for tenantId={} userId={}: {}", tenantId, userId, e.getMessage());
        }
        return new Requester(null, false);
    }

    public boolean isInboxMember(String inboxId, String memberId) {
        return memberId != null && !memberId.isBlank()
                && teamInboxMemberRepository.findByInboxIdAndMemberId(inboxId, memberId).isPresent();
    }

    public boolean canHandle(Requester requester, Conversation conversation) {
        if (requester.admin() || conversation.getInbox() == null) {
            return true;
        }
        if (!requester.hasMemberId()) {
            return false;
        }
        return requester.memberId().equals(conversation.getAssignedAgentId())
                || isInboxMember(conversation.getInbox().getId(), requester.memberId());
    }
}
